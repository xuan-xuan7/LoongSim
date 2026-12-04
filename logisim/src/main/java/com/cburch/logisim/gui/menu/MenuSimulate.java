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

package com.cburch.logisim.gui.menu;

import static com.cburch.logisim.gui.Strings.S;

import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.circuit.CircuitEvent;
import com.cburch.logisim.circuit.CircuitListener;
import com.cburch.logisim.circuit.CircuitState;
import com.cburch.logisim.circuit.Simulator;
import com.cburch.logisim.circuit.SimulatorEvent;
import com.cburch.logisim.circuit.SimulatorListener;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.util.StringUtil;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import javax.swing.ButtonGroup;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.KeyStroke;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

@SuppressWarnings("serial")
public class MenuSimulate extends Menu {

  private class CircuitStateMenuItem extends JMenuItem implements CircuitListener, ActionListener {

    private CircuitState circuitState;

    public CircuitStateMenuItem(CircuitState circuitState) {
      this.circuitState = circuitState;

      Circuit circuit = circuitState.getCircuit();
      circuit.addCircuitListener(this);
      this.setText(circuit.getName());
      addActionListener(this);
    }

    @Override
    public void actionPerformed(ActionEvent e) {
      menubar.fireStateChanged(currentSim, circuitState);
    }

    @Override
    public void circuitChanged(CircuitEvent event) {
      if (event.getAction() == CircuitEvent.ACTION_SET_NAME) {
        this.setText(circuitState.getCircuit().getName());
      }
    }

    void unregister() {
      Circuit circuit = circuitState.getCircuit();
      circuit.removeCircuitListener(this);
    }
  }

  private class MyListener implements ActionListener, SimulatorListener, ChangeListener {

    @Override
    public void actionPerformed(ActionEvent e) {
      Object src = e.getSource();
      Project proj = menubar.getProject();
      Simulator sim = proj == null ? null : proj.getSimulator();
      if (src == LogisimMenuBar.SIMULATE_STOP) {
        if (sim != null) {
          sim.setIsRunning(false);
          proj.repaintCanvas();
        }
      } else if (src == LogisimMenuBar.SIMULATE_RUN) {
        if (sim != null) {
          sim.setIsRunning(true);
          proj.repaintCanvas();
        }
      } else if (src == runToggle || src == LogisimMenuBar.SIMULATE_RUN_TOGGLE) {
        if (sim != null) {
          sim.setIsRunning(!sim.isRunning());
          proj.repaintCanvas();
        }
      } else if (src == reset) {
        if (sim != null) {
          sim.requestReset();
        }
      } else if (src == step || src == LogisimMenuBar.SIMULATE_STEP) {
        if (sim != null) {
          sim.setIsRunning(false);
          sim.step();
        }
      } else if (src == tickHalf || src == LogisimMenuBar.TICK_HALF) {
        if (sim != null) {
          sim.tick(1);
        }
      } else if (src == tickFull || src == LogisimMenuBar.TICK_FULL) {
          if (sim != null) {
            sim.tick(2);
          }
      } else if (src == ticksEnabled || src == LogisimMenuBar.TICK_ENABLE) {
        if (sim != null) {
          sim.setIsTicking(!sim.isTicking());
        }
      } else if (src == chrono) {
        menubar.getProject().openChronoFrame();
      }
    }

    @Override
    public void propagationCompleted(SimulatorEvent e) {}

    @Override
    public void simulatorStateChanged(SimulatorEvent e) {
      Simulator sim = e.getSource();
      if (sim != currentSim) {
        return;
      }
      computeEnabled();
      runToggle.setSelected(sim.isRunning());
      ticksEnabled.setSelected(sim.isTicking());
      double freq = sim.getTickFrequency();
      for (int i = 0; i < tickFreqs.length; i++) {
        TickFrequencyChoice item = tickFreqs[i];
        item.setSelected(freq == item.freq);
      }
    }

    @Override
    public void stateChanged(ChangeEvent e) {
    }

    @Override
    public void tickCompleted(SimulatorEvent e) {}
  }

  private class TickFrequencyChoice extends JRadioButtonMenuItem implements ActionListener {

    private double freq;

    public TickFrequencyChoice(double value) {
      freq = value;
      addActionListener(this);
    }

    @Override
    public void actionPerformed(ActionEvent e) {
      if (currentSim != null) {
        currentSim.setTickFrequency(freq);
      }
    }

    public void localeChanged() {
      double f = freq;
      if (f < 1000) {
        String hzStr;
        if (Math.abs(f - Math.round(f)) < 0.0001) {
          hzStr = "" + (int) Math.round(f);
        } else {
          hzStr = "" + f;
        }
        setText(StringUtil.format(S.get("simulateTickFreqItem"), hzStr));
      } else {
        String kHzStr;
        double kf = Math.round(f / 100) / 10.0;
        if (kf == Math.round(kf)) {
          kHzStr = "" + (int) kf;
        } else {
          kHzStr = "" + kf;
        }
        setText(StringUtil.format(S.get("simulateTickKFreqItem"), kHzStr));
      }
    }
  }

  public static ArrayList<String> getTickFrequencyStrings() {
    ArrayList<String> result = new ArrayList<String>();
    for (int i = 0; i < SupportedTickFrequencies.length; i++) {
      if (SupportedTickFrequencies[i] < 1000) {
        String hzStr;
        if (Math.abs(SupportedTickFrequencies[i] - Math.round(SupportedTickFrequencies[i]))
            < 0.0001) {
          hzStr = "" + (int) Math.round(SupportedTickFrequencies[i]);
        } else {
          hzStr = "" + SupportedTickFrequencies[i];
        }
        result.add(StringUtil.format(S.get("simulateTickFreqItem"), hzStr));
      } else {
        String kHzStr;
        double kf = Math.round(SupportedTickFrequencies[i] / 100) / 10.0;
        if (kf == Math.round(kf)) {
          kHzStr = "" + (int) kf;
        } else {
          kHzStr = "" + kf;
        }
        result.add(StringUtil.format(S.get("simulateTickKFreqItem"), kHzStr));
      }
    }
    return result;
  }

  public static final Double[] SupportedTickFrequencies = {
    2048000.0 ,1024000.0, 512000.0, 256000.0, 128000.0, 64000.0,
    32000.0, 16000.0, 8000.0, 4000.0, 2000.0, 1000.0,
    512.0, 256.0, 128.0, 64.0, 32.0, 16.0, 8.0, 4.0, 2.0, 1.0, 0.5, 0.25
  };
  private LogisimMenuBar menubar;
  private MyListener myListener = new MyListener();
  private CircuitState currentState = null;
  private CircuitState bottomState = null;
  private Simulator currentSim = null;
  private MenuItemCheckImpl runToggle;
  private JMenuItem reset = new JMenuItem();
  private MenuItemImpl step;
  private MenuItemCheckImpl ticksEnabled;
  private MenuItemImpl tickHalf;
  private MenuItemImpl tickFull;
  private JMenu tickFreq = new JMenu();
  private TickFrequencyChoice[] tickFreqs = new TickFrequencyChoice[SupportedTickFrequencies.length];
  private JMenu downStateMenu = new JMenu();
  private ArrayList<CircuitStateMenuItem> downStateItems = new ArrayList<CircuitStateMenuItem>();
  private JMenu upStateMenu = new JMenu();
  private ArrayList<CircuitStateMenuItem> upStateItems = new ArrayList<CircuitStateMenuItem>();
  private JMenuItem chrono = new JMenuItem();

  public MenuSimulate(LogisimMenuBar menubar) {
    this.menubar = menubar;
    runToggle = new MenuItemCheckImpl(this, LogisimMenuBar.SIMULATE_RUN_TOGGLE);
    step = new MenuItemImpl(this, LogisimMenuBar.SIMULATE_STEP);
    ticksEnabled = new MenuItemCheckImpl(this, LogisimMenuBar.TICK_ENABLE);
    tickHalf = new MenuItemImpl(this, LogisimMenuBar.TICK_HALF);
    tickFull = new MenuItemImpl(this, LogisimMenuBar.TICK_FULL);

    menubar.registerItem(LogisimMenuBar.SIMULATE_RUN_TOGGLE, runToggle);
    menubar.registerItem(LogisimMenuBar.SIMULATE_STEP, step);
    menubar.registerItem(LogisimMenuBar.TICK_ENABLE, ticksEnabled);
    menubar.registerItem(LogisimMenuBar.TICK_HALF, tickHalf);
    menubar.registerItem(LogisimMenuBar.TICK_FULL, tickFull);

    int menuMask = getToolkit().getMenuShortcutKeyMask();
    runToggle.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_E, menuMask));
    reset.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_R, menuMask));
    step.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_I, menuMask));
    tickHalf.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_T, menuMask));
    tickFull.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0));
    ticksEnabled.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_K, menuMask));

    ButtonGroup bgroup = new ButtonGroup();
    for (int i = 0; i < SupportedTickFrequencies.length; i++) {
      tickFreqs[i] = new TickFrequencyChoice(SupportedTickFrequencies[i]);
      bgroup.add(tickFreqs[i]);
      tickFreq.add(tickFreqs[i]);
    }

    add(runToggle);
    add(step);
    add(reset);
    addSeparator();
    add(upStateMenu);
    add(downStateMenu);
    addSeparator();
    add(tickHalf);
    add(tickFull);
    add(ticksEnabled);
    add(tickFreq);
    addSeparator();
    add(chrono);

    setEnabled(false);
    runToggle.setEnabled(false);
    reset.setEnabled(false);
    step.setEnabled(false);
    upStateMenu.setEnabled(false);
    downStateMenu.setEnabled(false);
    tickHalf.setEnabled(false);
    tickFull.setEnabled(false);
    ticksEnabled.setEnabled(false);
    tickFreq.setEnabled(false);

    runToggle.addChangeListener(myListener);
    menubar.addActionListener(LogisimMenuBar.SIMULATE_RUN_TOGGLE, myListener);
    menubar.addActionListener(LogisimMenuBar.SIMULATE_STEP, myListener);
    menubar.addActionListener(LogisimMenuBar.TICK_ENABLE, myListener);
    menubar.addActionListener(LogisimMenuBar.TICK_HALF, myListener);
    menubar.addActionListener(LogisimMenuBar.TICK_FULL, myListener);
    reset.addActionListener(myListener);
    chrono.addActionListener(myListener);

    computeEnabled();
  }

  private void clearItems(ArrayList<CircuitStateMenuItem> items) {
    for (CircuitStateMenuItem item : items) {
      item.unregister();
    }
    items.clear();
  }

  @Override
  void computeEnabled() {
    boolean present = currentState != null;
    Simulator sim = this.currentSim;
    boolean simRunning = sim != null && sim.isRunning();
    setEnabled(present);
    runToggle.setEnabled(present);
    reset.setEnabled(present);
    step.setEnabled(present);
    upStateMenu.setEnabled(present);
    downStateMenu.setEnabled(present);
    tickHalf.setEnabled(present);
    tickFull.setEnabled(present);
    ticksEnabled.setEnabled(present);
    tickFreq.setEnabled(present);
    menubar.fireEnableChanged();
  }

  public void localeChanged() {
    this.setText(S.get("simulateMenu"));
    runToggle.setText(S.get("simulateRunItem"));
    reset.setText(S.get("simulateResetItem"));
    step.setText(S.get("simulateStepItem"));
    tickHalf.setText(S.get("simulateTickHalfItem"));
    tickFull.setText(S.get("simulateTickFullItem"));
    ticksEnabled.setText(S.get("simulateTickItem"));
    tickFreq.setText(S.get("simulateTickFreqMenu"));
    for (int i = 0; i < tickFreqs.length; i++) {
      tickFreqs[i].localeChanged();
    }
    downStateMenu.setText(S.get("simulateDownStateMenu"));
    upStateMenu.setText(S.get("simulateUpStateMenu"));
    chrono.setText(S.get("simulateChronoItem"));
  }

  private void recreateStateMenu(JMenu menu, ArrayList<CircuitStateMenuItem> items, int code) {
    menu.removeAll();
    menu.setEnabled(items.size() > 0);
    boolean first = true;
    int mask = getToolkit().getMenuShortcutKeyMask();
    for (int i = items.size() - 1; i >= 0; i--) {
      JMenuItem item = items.get(i);
      menu.add(item);
      if (first) {
        item.setAccelerator(KeyStroke.getKeyStroke(code, mask));
        first = false;
      } else {
        item.setAccelerator(null);
      }
    }
  }

  private void recreateStateMenus() {
    recreateStateMenu(downStateMenu, downStateItems, KeyEvent.VK_RIGHT);
    recreateStateMenu(upStateMenu, upStateItems, KeyEvent.VK_LEFT);
  }

  public void setCurrentState(Simulator sim, CircuitState value) {
    if (currentState == value) {
      return;
    }
    Simulator oldSim = currentSim;
    CircuitState oldState = currentState;
    currentSim = sim;
    currentState = value;
    if (bottomState == null) {
      bottomState = currentState;
    } else if (currentState == null) {
      bottomState = null;
    } else {
      CircuitState cur = bottomState;
      while (cur != null && cur != currentState) {
        cur = cur.getParentState();
      }
      if (cur == null) {
        bottomState = currentState;
      }
    }

    boolean oldPresent = oldState != null;
    boolean present = currentState != null;
    if (oldPresent != present) {
      computeEnabled();
    }

    if (currentSim != oldSim) {
      double freq = currentSim == null ? 1.0 : currentSim.getTickFrequency();
      for (int i = 0; i < tickFreqs.length; i++) {
        tickFreqs[i].setSelected(Math.abs(tickFreqs[i].freq - freq) < 0.001);
      }

      if (oldSim != null) {
        oldSim.removeSimulatorListener(myListener);
      }
      if (currentSim != null) {
        currentSim.addSimulatorListener(myListener);
      }
      myListener.simulatorStateChanged(new SimulatorEvent(sim));
    }

    clearItems(downStateItems);
    CircuitState cur = bottomState;
    while (cur != null && cur != currentState) {
      downStateItems.add(new CircuitStateMenuItem(cur));
      cur = cur.getParentState();
    }
    if (cur != null) {
      cur = cur.getParentState();
    }
    clearItems(upStateItems);
    while (cur != null) {
      upStateItems.add(0, new CircuitStateMenuItem(cur));
      cur = cur.getParentState();
    }
    recreateStateMenus();
  }
}
