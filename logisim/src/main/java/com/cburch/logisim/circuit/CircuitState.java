/**
 * This file is part of logisim-evolution.
 *
 * Logisim-evolution is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Logisim-evolution is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * for more details.
 *
 * You should have received a copy of the GNU General Public License along 
 * with logisim-evolution. If not, see <http://www.gnu.org/licenses/>.
 *
 * Original code by Carl Burch (http://www.cburch.com), 2011.
 * Subsequent modifications by:
 *   + College of the Holy Cross
 *     http://www.holycross.edu
 *   + Haute École Spécialisée Bernoise/Berner Fachhochschule
 *     http://www.bfh.ch
 *   + Haute École du paysage, d'ingénierie et d'architecture de Genève
 *     http://hepia.hesge.ch/
 *   + Haute École d'Ingénierie et de Gestion du Canton de Vaud
 *     http://www.heig-vd.ch/
 */

package com.cburch.logisim.circuit;

import com.cburch.logisim.circuit.Propagator.SetData;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.comp.ComponentDrawContext;
import com.cburch.logisim.comp.ComponentState;
import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.instance.Instance;
import com.cburch.logisim.instance.InstanceData;
import com.cburch.logisim.instance.InstanceFactory;
import com.cburch.logisim.instance.InstanceState;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.std.memory.Ram;
import com.cburch.logisim.std.memory.RamState;
import com.cburch.logisim.std.wiring.Clock;
import com.cburch.logisim.std.wiring.Pin;
import java.util.Collection;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

public class CircuitState implements InstanceData {

  private class MyCircuitListener implements CircuitListener {
    public void circuitChanged(CircuitEvent event) {
      int action = event.getAction();

      /* Component was added */
      if (action == CircuitEvent.ACTION_ADD) {
        Component comp = (Component) event.getData();
        if (comp instanceof Wire) {
          Wire w = (Wire) comp;
          markPointAsDirty(w.getEnd0());
          markPointAsDirty(w.getEnd1());
        } else {
          markComponentAsDirty(comp);
        }
      }

      /* Component was removed */
      else if (action == CircuitEvent.ACTION_REMOVE) {
        Component comp = (Component) event.getData();
        if (!(comp.getFactory() instanceof SubcircuitFactory)
            && getData(comp) != null && getData(comp) instanceof ComponentDataGuiProvider) {
          ((ComponentDataGuiProvider)getData(comp)).destroy();
        }
        if (comp instanceof Wire) {
          Wire w = (Wire) comp;
          markPointAsDirty(w.getEnd0());
          markPointAsDirty(w.getEnd1());
        } else {
          if (base != null) base.checkComponentEnds(CircuitState.this, comp);
          synchronized (dirtyLock) {
            dirtyComponents.remove(comp);
          }
        }
      }

      /* Whole circuit was cleared */
      else if (action == CircuitEvent.ACTION_CLEAR) {
        substates.clear();
        wireData = null;
        for (Component c : componentData.keySet()) {
          Object val = componentData.get(c);
          if (val instanceof ComponentDataGuiProvider)
            ((ComponentDataGuiProvider) val).destroy();
          else if (val instanceof CircuitState) {
            ((CircuitState) val).reset();
          }
        }
        componentData.clear();
        values.clear();
        synchronized (dirtyLock) {
          dirtyComponents.clear();
          dirtyPoints.clear();
        }
        hasDirtyComponents = false;
        hasDirtyPoints = false;
        causes.clear();
      }

      /* Component changed */
      else if (action == CircuitEvent.ACTION_CHANGE) {
        Object data = event.getData();
        if (data instanceof Collection) {
          @SuppressWarnings("unchecked")
          Collection<Component> comps = (Collection<Component>) data;
          markComponentsDirty(comps);
          if (base != null) {
            for (Component comp : comps) {
              base.checkComponentEnds(CircuitState.this, comp);
            }
          }
        } else {
          Component comp = (Component) event.getData();
          markComponentAsDirty(comp);
          if (base != null) base.checkComponentEnds(CircuitState.this, comp);
        }
      } else if (action == CircuitEvent.ACTION_INVALIDATE) {
        Component comp = (Component) event.getData();
        markComponentAsDirty(comp);
        // TODO detemine if this should really be missing if (base !=
        // null) base.checkComponentEnds(CircuitState.this, comp);
      } else if (action == CircuitEvent.TRANSACTION_DONE) {
        ReplacementMap map = event.getResult().getReplacementMap(circuit);
        if (map == null) return;
        for (Component comp : map.getReplacedComponents()) {
          Object compState = componentData.remove(comp);
          if (compState == null) continue;
          Class<?> compFactory = comp.getFactory().getClass();
          boolean isSubcircuit = comp.getFactory() instanceof SubcircuitFactory;
          boolean found = false;
          for (Component repl : map.get(comp)) {
            boolean matches = isSubcircuit
                ? repl.getFactory() == comp.getFactory()
                : repl.getFactory().getClass() == compFactory;
            if (matches) {
              found = true;
              if (compState instanceof CircuitState) {
                CircuitState sub = (CircuitState) compState;
                sub.parentComp = repl;
                setData(repl, sub);
              } else {
                setData(repl, compState);
              }
              break;
            }
          }
          if (!found && compState instanceof RamState) Ram.closeHexFrame((RamState) compState);
          if (!found && compState instanceof CircuitState) {
            CircuitState sub = (CircuitState) compState;
            substates.remove(sub);
            sub.parentState = null;
            sub.parentComp = null;
            sub.reset();
          }
        }
      }
    }
  }

  private MyCircuitListener myCircuitListener = new MyCircuitListener();
  private Propagator base = null; // base of tree of CircuitStates
  private Project proj; // project where circuit liespr
  private Circuit circuit; // circuit being simulated

  private CircuitState parentState = null; // parent in tree of CircuitStates
  private Component parentComp = null; // subcircuit component containing this
  // state
  private CopyOnWriteArraySet<CircuitState> substates = new CopyOnWriteArraySet<CircuitState>();

  private CircuitWires.State wireData = null;
  private ConcurrentHashMap<Component, Object> componentData = new ConcurrentHashMap<Component, Object>();
  private Map<Location, Value> values = new ConcurrentHashMap<Location, Value>();
  private final Object dirtyLock = new Object();
  private HashSet<Component> dirtyComponents = new HashSet<Component>();
  private HashSet<Location> dirtyPoints = new HashSet<Location>();
  private volatile boolean hasDirtyComponents = false;
  private volatile boolean hasDirtyPoints = false;
  ConcurrentHashMap<Location, SetData> causes = new ConcurrentHashMap<Location, SetData>();

  private static int lastId = 0;
  private int id = lastId++;

  public CircuitState(Project proj, Circuit circuit) {
    this.proj = proj;
    this.circuit = circuit;
    circuit.addCircuitListener(myCircuitListener);
  }

  @Override
  public CircuitState clone() {
    return cloneState();
  }

  public CircuitState cloneState() {
    CircuitState ret = new CircuitState(proj, circuit);
    ret.copyFrom(this, new Propagator(ret), null);
    ret.parentComp = null;
    ret.parentState = null;
    return ret;
  }

  public boolean containsKey(Location pt) {
    return pt != null && values.containsKey(pt);
  }

  private void copyFrom(CircuitState src, Propagator base, CircuitState newParent) {
    this.base = base;
    this.parentComp = src.parentComp;
    this.parentState = newParent;
    HashMap<CircuitState, CircuitState> substateData = new HashMap<CircuitState, CircuitState>();
    this.substates = new CopyOnWriteArraySet<CircuitState>();
    for (CircuitState oldSub : src.substates) {
      CircuitState newSub = new CircuitState(src.proj, oldSub.circuit);
      newSub.copyFrom(oldSub, base, this);
      this.substates.add(newSub);
      substateData.put(oldSub, newSub);
    }
    for (Component key : src.componentData.keySet()) {
      Object oldValue = src.componentData.get(key);
      if (oldValue instanceof CircuitState) {
        Object newValue = substateData.get(oldValue);
        if (newValue != null) this.componentData.put(key, newValue);
        else this.componentData.remove(key);
      } else if (oldValue != null) {
        Object newValue;
        if (oldValue instanceof ComponentState) {
          newValue = ((ComponentState) oldValue).clone();
        } else {
          newValue = oldValue;
        }
        if (newValue != null) this.componentData.put(key, newValue);
      }
    }
    for (Location key : src.causes.keySet()) {
      Propagator.SetData oldValue = src.causes.get(key);
      if (oldValue != null) {
        Propagator.SetData newValue = oldValue.cloneFor(this);
        this.causes.put(key, newValue);
      }
    }
    if (src.wireData != null) {
      this.wireData = (CircuitWires.State) src.wireData.clone();
    }
    this.values.putAll(src.values);
    synchronized (src.dirtyLock) {
      this.dirtyComponents.addAll(src.dirtyComponents);
      this.dirtyPoints.addAll(src.dirtyPoints);
    }
    if (!this.dirtyComponents.isEmpty()) markDirtyComponentsUp();
    if (!this.dirtyPoints.isEmpty()) markDirtyPointsUp();
  }

  public void drawOscillatingPoints(ComponentDrawContext context) {
    if (base != null) base.drawOscillatingPoints(context);
  }

  //
  // public methods
  //
  public Circuit getCircuit() {
    return circuit;
  }

  Value getComponentOutputAt(Location p) {
    // for CircuitWires - to get values, ignoring wires' contributions
    if (p == null) return Value.UNKNOWN;
    Propagator.SetData cause_list = causes.get(p);
    return Propagator.computeValue(cause_list);
  }

  public Object getData(Component comp) {
    return comp == null ? null : componentData.get(comp);
  }

  public InstanceState getInstanceState(Component comp) {
    Object factory = comp.getFactory();
    if (factory instanceof InstanceFactory) {
      return ((InstanceFactory) factory).createInstanceState(this, comp);
    } else {
      throw new RuntimeException("getInstanceState requires instance component");
    }
  }

  public InstanceState getInstanceState(Instance instance) {
    Object factory = instance.getFactory();
    if (factory instanceof InstanceFactory) {
      return ((InstanceFactory) factory).createInstanceState(this, instance);
    } else {
      throw new RuntimeException("getInstanceState requires instance component");
    }
  }

  public CircuitState getParentState() {
    return parentState;
  }

  public Project getProject() {
    return proj;
  }

  public Propagator getPropagator() {
    if (base == null) {
      base = new Propagator(this);
      markAllComponentsDirty();
    }
    return base;
  }

  Component getSubcircuit() {
    return parentComp;
  }

  public Set<CircuitState> getSubstates() { // returns Set of CircuitStates
    return substates;
  }

  public Value getValue(Location pt) {
    if (pt == null) return Value.UNKNOWN;
    Value ret = values.get(pt);
    if (ret != null) return ret;

    BitWidth wid = circuit.getWidth(pt);
    return Value.createUnknown(wid);
  }

  Value getValueByWire(Location p) {
    return p == null ? null : values.get(p);
  }

  CircuitWires.State getWireData() {
    return wireData;
  }

  //
  // methods for other classes within package
  //
  public boolean isSubstate() {
    return parentState != null;
  }

  //
  // private methods
  //
  private void markDirtyComponentsUp() {
    for (CircuitState s = this; s != null && !s.hasDirtyComponents; s = s.parentState) {
      s.hasDirtyComponents = true;
    }
  }

  private void markDirtyPointsUp() {
    for (CircuitState s = this; s != null && !s.hasDirtyPoints; s = s.parentState) {
      s.hasDirtyPoints = true;
    }
  }

  private void markAllComponentsDirty() {
    synchronized (dirtyLock) {
      dirtyComponents.addAll(circuit.getNonWires());
    }
    markDirtyComponentsUp();
  }

  public void markComponentAsDirty(Component comp) {
    if (comp == null) return;
    synchronized (dirtyLock) {
      dirtyComponents.add(comp);
    }
    markDirtyComponentsUp();
  }

  public void markComponentsDirty(Collection<Component> comps) {
    if (comps == null || comps.isEmpty()) return;
    synchronized (dirtyLock) {
      dirtyComponents.addAll(comps);
    }
    markDirtyComponentsUp();
  }

  public void markPointAsDirty(Location pt) {
    if (pt == null) return;
    synchronized (dirtyLock) {
      dirtyPoints.add(pt);
    }
    markDirtyPointsUp();
  }

  void processDirtyComponents() {
    if (!hasDirtyComponents) return;
    hasDirtyComponents = false;
    HashSet<Component> toProcess;
    synchronized (dirtyLock) {
      if (dirtyComponents.isEmpty()) {
        toProcess = null;
      } else {
        toProcess = dirtyComponents;
        dirtyComponents = new HashSet<Component>(Math.max(16, toProcess.size()));
      }
    }
    if (toProcess != null) {
      for (Component comp : toProcess) {
        comp.propagate(this);
        if (comp.getFactory() instanceof Pin && parentState != null) {
          // should be propagated in superstate
          parentComp.propagate(parentState);
        }
      }
    }

    for (CircuitState substate : substates) {
      if (substate != null) substate.processDirtyComponents();
    }
  }

  void processDirtyPoints() {
    boolean mapVoided = circuit.wires.isMapVoided();
    if (hasDirtyPoints || mapVoided) {
      hasDirtyPoints = false;
      HashSet<Location> dirty;
      synchronized (dirtyLock) {
        if (dirtyPoints.isEmpty()) {
          dirty = new HashSet<Location>();
        } else {
          dirty = dirtyPoints;
          dirtyPoints = new HashSet<Location>(Math.max(16, dirty.size()));
        }
      }
      if (mapVoided) {
        for (int i = 3; i >= 0; i--) {
          try {
            dirty.addAll(circuit.wires.points.getSplitLocations());
            break;
          } catch (ConcurrentModificationException e) {
            // try again...
            try {
              Thread.sleep(1);
            } catch (InterruptedException e2) {
            }
            if (i == 0) e.printStackTrace();
          }
        }
      }
      if (!dirty.isEmpty()) {
        circuit.wires.propagate(this, dirty);
      }
    }

    for (CircuitState substate : substates) {
      if (substate != null) substate.processDirtyPoints();
    }
  }

  void reset() {
    wireData = null;
    for (Iterator<Component> it = componentData.keySet().iterator(); it.hasNext(); ) {
      Component comp = it.next();
      if (comp.getFactory() instanceof Ram) {
        Ram ram = (Ram) comp.getFactory();
        boolean remove = ram.reset(this, Instance.getInstanceFor(comp));
        if (remove) it.remove();
      } else if (!(comp.getFactory() instanceof SubcircuitFactory)) {
        Object val = componentData.get(comp);
        if (val instanceof ComponentDataGuiProvider) {
          ((ComponentDataGuiProvider) val).destroy();
        }
        it.remove();
      }
    }
    values.clear();
    synchronized (dirtyLock) {
      dirtyComponents.clear();
      dirtyPoints.clear();
    }
    hasDirtyComponents = false;
    hasDirtyPoints = false;
    causes.clear();
    markAllComponentsDirty();

    for (CircuitState sub : substates) {
      sub.reset();
    }
  }

  public void setData(Component comp, Object data) {
    if (comp == null) return;
    Object existing = componentData.get(comp);
    if (existing != data) {
      if (existing instanceof CircuitState) {
        CircuitState oldState = (CircuitState) existing;
        if (oldState.parentComp == comp) {
          substates.remove(oldState);
          oldState.parentState = null;
          oldState.parentComp = null;
          oldState.reset();
        }
      } else if (existing instanceof ComponentDataGuiProvider) {
        ((ComponentDataGuiProvider) existing).destroy();
      }
      if (data instanceof CircuitState) {
        CircuitState newState = (CircuitState) data;
        if (newState.parentState != this) {
          substates.add(newState);
          newState.base = this.base;
          newState.parentState = this;
          newState.parentComp = comp;
          newState.markAllComponentsDirty();
        }
      }
    }
    if (data == null) {
      componentData.remove(comp);
    } else {
      componentData.put(comp, data);
    }
  }

  public void setValue(Location pt, Value val, Component cause, int delay) {
    if (base != null) base.setValue(this, pt, val, cause, delay);
  }

  void setValueByWire(Location p, Value v) {
    // for CircuitWires - to set value at point
    if (p == null) return;
    boolean changed;
    if (v == null || v == Value.NIL) {
      Object old = values.remove(p);
      changed = (old != null && old != Value.NIL);
    } else {
      Object old = values.put(p, v);
      changed = !v.equals(old);
    }
    if (changed) {
      boolean found = false;
      for (Component comp : circuit.getComponents(p)) {
        if (!(comp instanceof Wire) && !(comp instanceof Splitter)) {
          found = true;
          markComponentAsDirty(comp);
        }
      }
      // NOTE: this will cause a double-propagation on components
      // whose outputs have just changed.

      if (found && base != null) base.locationTouched(this, p);
    }
  }

  void setWireData(CircuitWires.State data) {
    wireData = data;
  }

  boolean tick(int ticks) {
    boolean ret = false;
    for (Component clock : circuit.getClocks()) {
      ret |= Clock.tick(this, ticks, clock);
    }

    for (CircuitState substate : substates) {
      if (substate != null) ret |= substate.tick(ticks);
    }
    return ret;
  }

  @Override
  public String toString() {
    return "State" + id + "[" + circuit.getName() + "]";
  }
}
