package com.cburch.logisim.circuit;

import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class SimulatorConcurrencyTest {
  @Test
  public void concurrentListenerMutationsDoNotThrowDuringPropagationEvents() throws Exception {
    Simulator sim = new Simulator();
    sim.setIsRunning(false);
    AtomicBoolean failed = new AtomicBoolean(false);
    AtomicInteger notifications = new AtomicInteger(0);
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch doneLatch = new CountDownLatch(2);

    Thread mutator =
        new Thread(
            () -> {
              try {
                startLatch.await();
                for (int i = 0; i < 300; i++) {
                  SimulatorListener listener =
                      new SimulatorListener() {
                        @Override
                        public void propagationCompleted(SimulatorEvent e) {
                          notifications.incrementAndGet();
                        }

                        @Override
                        public void simulatorStateChanged(SimulatorEvent e) {}

                        @Override
                        public void tickCompleted(SimulatorEvent e) {}
                      };
                  sim.addSimulatorListener(listener);
                  sim.removeSimulatorListener(listener);
                }
              } catch (Throwable t) {
                failed.set(true);
              } finally {
                doneLatch.countDown();
              }
            });

    Thread emitter =
        new Thread(
            () -> {
              try {
                startLatch.await();
                for (int i = 0; i < 300; i++) {
                  sim.firePropagationCompleted();
                  sim.fireTickCompleted();
                  sim.fireSimulatorStateChanged();
                }
              } catch (Throwable t) {
                failed.set(true);
              } finally {
                doneLatch.countDown();
              }
            });

    mutator.start();
    emitter.start();
    startLatch.countDown();
    assertTrue(doneLatch.await(10, TimeUnit.SECONDS));
    sim.shutDown();
    assertTrue("No concurrent modification or exception expected", !failed.get());
  }
}
