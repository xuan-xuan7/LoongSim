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
  private int ticksPerTickPhase;
  private int millisPerTickPhase;

  private boolean shouldTick;
  private int ticksPending;
  private boolean complete;

  public SimulatorTicker(Simulator.PropagationManager manager) {
    super("SimulationTicker");
    this.manager = manager;
    ticksPerTickPhase = 1;
    millisPerTickPhase = 1000;
    shouldTick = false;
    ticksPending = 0;
    complete = false;
  }

  @Override
  public void run() {
    long lastTickNanos = System.nanoTime();
    while (true) {
      boolean curShouldTick;
      int millis;
      int ticks;
      boolean wokeFromIdle = false;
      try {
        synchronized (this) {
          curShouldTick = shouldTick;
          millis = millisPerTickPhase;
          ticks = ticksPerTickPhase;
          while (!curShouldTick && ticksPending == 0 && !complete) {
            wokeFromIdle = true;
            wait();
            curShouldTick = shouldTick;
            millis = millisPerTickPhase;
            ticks = ticksPerTickPhase;
          }
        }
      } catch (InterruptedException e) {
        continue;
      }

      if (complete) break;
      if (wokeFromIdle) {
        lastTickNanos = System.nanoTime();
      }

      double periodNanos = (Math.max(1, millis) * 1_000_000.0) / Math.max(1, ticks);
      int toTick = 0;
      long now = System.nanoTime();
      if (curShouldTick) {
        long elapsed = now - lastTickNanos;
        if (elapsed >= periodNanos) {
          int due = (int) Math.min(16, Math.floor(elapsed / periodNanos));
          toTick = Math.max(1, due);
          if (elapsed > 200_000_000L) {
            lastTickNanos = now;
          } else {
            lastTickNanos += (long) (toTick * periodNanos);
          }
        }
      } else {
        toTick = ticksPending;
        lastTickNanos = now;
      }

      if (toTick > 0) {
        for (int i = 0; i < toTick; i++) {
          manager.requestTick();
        }
        synchronized (this) {
          if (ticksPending > toTick) ticksPending -= toTick;
          else ticksPending = 0;
        }
      }

      try {
        long nextTickNanos = lastTickNanos + (long) Math.ceil(periodNanos);
        long waitNanos = nextTickNanos - System.nanoTime();
        long waitMillis = waitNanos / 1_000_000L;
        if (waitMillis < 1) waitMillis = 1;
        if (waitMillis > 100) waitMillis = 100;
        Thread.sleep(waitMillis);
      } catch (InterruptedException e) {
      }
    }
  }

  synchronized void setAwake(boolean value) {
    shouldTick = value;
    if (shouldTick) notifyAll();
  }

  public synchronized void setTickFrequency(int millis, int ticks) {
    millisPerTickPhase = millis;
    ticksPerTickPhase = ticks;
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
