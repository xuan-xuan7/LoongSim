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

import com.cburch.logisim.util.UniquelyNamedThread;

class SimulatorTicker extends UniquelyNamedThread {
  private Simulator.PropagationManager manager;
  private double tickFrequency;

  private boolean shouldTick;
  private int ticksPending;
  private boolean complete;

  public SimulatorTicker(Simulator.PropagationManager manager) {
    super("SimulationTicker");
    this.manager = manager;
    tickFrequency = 1.0;
    shouldTick = false;
    ticksPending = 0;
    complete = false;
  }

  @Override
  public void run() {
    long lastTickNanos = System.nanoTime();
    while (true) {
      boolean curShouldTick;
      double curFreq;
      int curTicksPending;
      boolean wokeFromIdle = false;
      try {
        synchronized (this) {
          curShouldTick = shouldTick;
          curFreq = tickFrequency;
          curTicksPending = ticksPending;
          while (!(curShouldTick && curFreq > 0) && curTicksPending == 0 && !complete) {
            wokeFromIdle = true;
            wait();
            curShouldTick = shouldTick;
            curFreq = tickFrequency;
            curTicksPending = ticksPending;
          }
        }
      } catch (InterruptedException e) {
        continue;
      }

      if (complete) break;
      if (wokeFromIdle) {
        lastTickNanos = System.nanoTime();
      }

      if (!curShouldTick && curTicksPending > 0) {
        int toTick = Math.min(curTicksPending, 64);
        manager.requestManualTicks(toTick);
        synchronized (this) {
          if (ticksPending > toTick) ticksPending -= toTick;
          else ticksPending = 0;
        }
        lastTickNanos = System.nanoTime();
        continue;
      }

      if (!(curShouldTick && curFreq > 0)) {
        continue;
      }

      double periodNanos = 1_000_000_000.0 / curFreq;
      long now = System.nanoTime();
      long elapsed = now - lastTickNanos;
      if (elapsed >= periodNanos) {
        int due = (int) Math.min(256, Math.floor(elapsed / periodNanos));
        int toTick = Math.max(1, due);
        if (elapsed > 200_000_000L) {
          lastTickNanos = now;
        } else {
          lastTickNanos += (long) (toTick * periodNanos);
        }
        manager.requestTicks(toTick);
        synchronized (this) {
          if (ticksPending > toTick) ticksPending -= toTick;
          else ticksPending = 0;
        }
      }

      long nextTickNanos = lastTickNanos + (long) Math.ceil(periodNanos);
      long waitNanos = nextTickNanos - System.nanoTime();
      if (waitNanos > 0) {
        long waitMillis = Math.min(100L, Math.max(1L, waitNanos / 1_000_000L));
        try {
          Thread.sleep(waitMillis);
        } catch (InterruptedException e) {
        }
      } else if (manager.getTicksRequested() >= 64) {
        try {
          Thread.sleep(1);
        } catch (InterruptedException e) {
        }
      } else {
        Thread.yield();
      }
    }
  }

  synchronized void setAwake(boolean value) {
    shouldTick = value;
    if (shouldTick) notifyAll();
  }

  public synchronized void setTickFrequency(double freq) {
    tickFrequency = freq;
    notifyAll();
  }

  public synchronized void setTickFrequency(int millis, int ticks) {
    setTickFrequency((1000.0 * Math.max(1, ticks)) / Math.max(1, millis));
  }

  public synchronized void shutDown() {
    complete = true;
    notifyAll();
  }

  public synchronized void tick(int count) {
    ticksPending += count;
    notifyAll();
  }
}
