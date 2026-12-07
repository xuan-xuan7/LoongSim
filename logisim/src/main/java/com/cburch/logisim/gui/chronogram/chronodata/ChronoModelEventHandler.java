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

package com.cburch.logisim.gui.chronogram.chronodata;

import com.cburch.logisim.circuit.SubcircuitFactory;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.gui.chronogram.chronogui.ChronoFrame;
import com.cburch.logisim.gui.log.Model;
import com.cburch.logisim.gui.log.ModelEvent;
import com.cburch.logisim.gui.log.ModelListener;
import com.cburch.logisim.gui.log.Selection;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.std.wiring.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.SwingUtilities;

public class ChronoModelEventHandler implements ModelListener {

  private static final long REPAINT_INTERVAL_NANOS = 33_000_000L; // ~30 FPS
  private ChronoFrame chronoFrame;
  private ChronoData chronoData;
  // contains the signals order, as they are stored in the ModelListener
  private String[] signalNamesKeepOrder;

  private String lastSysclk = "0";
  private int sysclkPos = -1;
  private final AtomicBoolean repaintPending = new AtomicBoolean(false);
  private final AtomicBoolean repaintDirty = new AtomicBoolean(false);
  private final javax.swing.Timer trailingRepaintTimer;
  private volatile boolean disposed = false;
  private volatile long lastRepaintNanos = 0L;

  public ChronoModelEventHandler(ChronoFrame chronoFrame, Model model, Project prj)
      throws NoSysclkException {
    this.chronoFrame = chronoFrame;
    this.trailingRepaintTimer =
        new javax.swing.Timer(
            33,
            e -> {
              if (!disposed && repaintDirty.compareAndSet(true, false)) {
                lastRepaintNanos = System.nanoTime();
                chronoFrame.repaintAll(false);
              }
            });
    this.trailingRepaintTimer.setRepeats(false);

    this.chronoData = chronoFrame.getChronoData();
    model.addModelListener(this);

    Selection sel = model.getSelection();
    int columns = sel.size();
    signalNamesKeepOrder = new String[columns];
    for (int i = 0; i < columns; i++) {
      String name = "";
      Component[] path = sel.get(i).getPath();
      for (int k = 0; k < path.length; k++) {
        SubcircuitFactory circFact = (SubcircuitFactory) path[k].getFactory();
        name += circFact.getDisplayName() + "/";
      }
      name += sel.get(i).toShortString();
      signalNamesKeepOrder[i] = name;

      String value = sel.get(i).fetchValue(model.getCircuitState()).toString();
      // is the entry a bus?
      if (value.length() > 1)
        chronoData.put(name, new SignalDataBus(name, new ArrayList<String>()));
      else chronoData.put(name, new SignalData(name, new ArrayList<String>()));
      // add initial data
      chronoData.appendValueToSignal(name, value);
      chronoData.appendValueToSignal(name, value);

      // save sysclk position in signalNamesKeepOrder (prefer explicit "sysclk", else first Clock)
      if (name.equals("sysclk")) {
        sysclkPos = i;
      } else if (sysclkPos == -1 && sel.get(i).getComponent().getFactory() instanceof Clock) {
        sysclkPos = i;
      }
    }
    if (sysclkPos >= 0) {
      lastSysclk = sel.get(sysclkPos).fetchValue(model.getCircuitState()).toString();
    }
    // store signal order
    chronoData.setSignalOrder(new ArrayList<String>(Arrays.asList(signalNamesKeepOrder)));
  }

  public int getSysclkPos() {
    return sysclkPos;
  }

  @Override
  public void entryAdded(ModelEvent event, Value[] values) {
    if (chronoFrame.isRealTimeMode() && values != null && values.length == signalNamesKeepOrder.length) {
      try {
        boolean shouldSample = sysclkPos < 0
            || !values[sysclkPos].toString().equals(lastSysclk);
        if (shouldSample) {
          if (sysclkPos >= 0) {
            lastSysclk = values[sysclkPos].toString();
          }
          int pos = 0;

          synchronized (chronoData) {
            for (Value v : values) {
              chronoData.appendValueToSignal(signalNamesKeepOrder[pos++], v.toString());
            }
            chronoFrame.getChronoData().updateRealTimeExpandedBus();
          }
          scheduleRepaint();
        }
      } catch (Exception ex) {
        ex.printStackTrace();
      }
    }
  }

  private void scheduleRepaint() {
    if (disposed) return;
    long now = System.nanoTime();
    if (now - lastRepaintNanos >= REPAINT_INTERVAL_NANOS
        && repaintPending.compareAndSet(false, true)) {
      SwingUtilities.invokeLater(
          () -> {
            try {
              if (!disposed) {
                lastRepaintNanos = System.nanoTime();
                repaintDirty.set(false);
                chronoFrame.repaintAll(false);
              }
            } finally {
              repaintPending.set(false);
            }
          });
      return;
    }
    repaintDirty.set(true);
    if (repaintPending.compareAndSet(false, true)) {
      SwingUtilities.invokeLater(
          () -> {
            try {
              if (!disposed && repaintDirty.get() && !trailingRepaintTimer.isRunning()) {
                trailingRepaintTimer.restart();
              }
            } finally {
              repaintPending.set(false);
            }
          });
    }
  }

  public void dispose() {
    disposed = true;
    trailingRepaintTimer.stop();
  }

  @Override
  public void filePropertyChanged(ModelEvent event) {}

  @Override
  public void selectionChanged(ModelEvent event) {}
}
