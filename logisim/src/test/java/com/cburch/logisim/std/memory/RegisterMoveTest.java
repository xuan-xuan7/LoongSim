/* This file is part of LoongSim, distributed under the GNU GPL version 3 or later. */
package com.cburch.logisim.std.memory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.circuit.CircuitState;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.proj.Project;
import org.junit.Test;

public class RegisterMoveTest {
  @Test
  public void movingAnUnclockedRegisterPreservesItsValue() {
    Project project = new Project(LogisimFile.createNew(new Loader(null), null));
    try {
      var state = project.getCircuitState();
      var circuit = state.getCircuit();
      circuit.SetProject(project);
      var factory = new Register();
      var attributes = factory.createAttributeSet();
      attributes.setValue(StdAttr.WIDTH, BitWidth.create(8));
      var register = factory.createComponent(Location.create(100, 100), attributes);
      var add = new CircuitMutation(circuit);
      add.add(register);
      add.execute();
      state.getPropagator().propagate();

      var stored = Value.createKnown(BitWidth.create(8), 0x5a);
      ((RegisterData) state.getData(register)).setValue(stored);
      var moved = factory.createComponent(Location.create(200, 100), (AttributeSet) attributes.clone());
      var move = new CircuitMutation(circuit);
      move.replace(register, moved);
      move.execute();
      state.getPropagator().propagate();

      assertEquals(stored, ((RegisterData) state.getData(moved)).getValue());
    } finally {
      project.getSimulator().shutDown();
    }
  }

  @Test
  public void movingSubcircuitPreservesInternalRegisterAndDeletingCleansUp() {
    Project project = new Project(LogisimFile.createNew(new Loader(null), null));
    try {
      var topState = project.getCircuitState();
      var top = topState.getCircuit();
      top.SetProject(project);

      var sub = new Circuit("sub", project.getLogisimFile(), project);
      project.getLogisimFile().addCircuit(sub);
      var regFactory = new Register();
      var regAttrs = regFactory.createAttributeSet();
      regAttrs.setValue(StdAttr.WIDTH, BitWidth.create(8));
      var reg = regFactory.createComponent(Location.create(100, 100), regAttrs);
      var addReg = new CircuitMutation(sub);
      addReg.add(reg);
      addReg.execute();

      var subFactory = sub.getSubcircuitFactory();
      var subComp = subFactory.createComponent(Location.create(100, 100), subFactory.createAttributeSet());
      var addSub = new CircuitMutation(top);
      addSub.add(subComp);
      addSub.execute();
      topState.getPropagator().propagate();

      var subState = subFactory.getSubstate(topState, subComp);
      var stored = Value.createKnown(BitWidth.create(8), 0x3c);
      ((RegisterData) subState.getData(reg)).setValue(stored);

      var movedSubComp = subFactory.createComponent(
          Location.create(200, 100), subFactory.createAttributeSet());
      var moveSub = new CircuitMutation(top);
      moveSub.replace(subComp, movedSubComp);
      moveSub.execute();
      topState.getPropagator().propagate();

      var movedSubState = subFactory.getSubstate(topState, movedSubComp);
      assertSame(subState, movedSubState);
      assertEquals(stored, ((RegisterData) movedSubState.getData(reg)).getValue());

      var deleteSub = new CircuitMutation(top);
      deleteSub.remove(movedSubComp);
      deleteSub.execute();
      assertNull(topState.getData(movedSubComp));
      assertNull(subState.getData(reg));
    } finally {
      project.getSimulator().shutDown();
    }
  }
}
