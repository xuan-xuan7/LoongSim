package com.cburch.logisim.gui.main;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.circuit.Simulator;
import com.cburch.logisim.circuit.SimulatorEvent;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public class TickCounterTest {
  @Test
  public void handlesWrapAroundAndConcurrentReads() throws Exception {
    Simulator sim = new Simulator();
    sim.setIsRunning(false);
    sim.setIsTicking(true);
    sim.setTickFrequency(4000.0);

    TickCounter counter = new TickCounter();
    SimulatorEvent ev = new SimulatorEvent(sim);
    AtomicReference<Throwable> error = new AtomicReference<>();
    CountDownLatch done = new CountDownLatch(1);

    Thread reader =
        new Thread(
            () -> {
              try {
                for (int i = 0; i < 500; i++) {
                  counter.getTickRate();
                }
              } catch (Throwable t) {
                error.set(t);
              } finally {
                done.countDown();
              }
            });
    reader.start();

    for (int i = 0; i < 1200; i++) {
      counter.tickCompleted(ev);
      if (i % 400 == 0) {
        Thread.sleep(2);
      }
    }
    assertTrue(done.await(5, TimeUnit.SECONDS));
    assertTrue(error.get() == null);
    String rate = counter.getTickRate();
    assertFalse(rate.isEmpty());
    sim.shutDown();
  }
}
