/* This file is part of LoongSim, distributed under the GNU GPL version 3 or later. */
package com.cburch.logisim.std.wiring;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.circuit.CircuitEvent;
import com.cburch.logisim.circuit.CircuitListener;
import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.circuit.CircuitState;
import com.cburch.logisim.circuit.Simulator;
import com.cburch.logisim.circuit.SimulatorEvent;
import com.cburch.logisim.circuit.SimulatorListener;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.data.Attribute;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.proj.Project;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.Test;

public class PowerOnResetTest {
  private static final Location OUTPUT = Location.create(100, 100);
  private static final Location MOVED_OUTPUT = Location.create(200, 100);

  @Test
  public void expiredResetPropagatesWithoutAnotherClockTickOrEdit() {
    try (var circuit = new PorCircuit()) {
      circuit.start();
      circuit.initialOutput.awaitHigh();
      circuit.initialOutput.awaitLow();
    }
  }

  @Test
  public void movingAnAssertedResetLetsItExpireAtTheNewLocation() throws Exception {
    try (var circuit = new PorCircuit()) {
      circuit.start();
      circuit.initialOutput.awaitHigh();
      SwingUtilities.invokeAndWait(circuit::move);
      circuit.movedOutput.awaitHigh();
      circuit.movedOutput.awaitLow();
    }
  }

  @Test
  public void expiryWhilePausedPropagatesOnResume() throws Exception {
    try (var circuit = new PorCircuit()) {
      var expired = new CountDownLatch(1);
      CircuitListener expiryListener = event -> {
        if (event.getAction() == CircuitEvent.ACTION_INVALIDATE
            && event.getData() == circuit.component) {
          expired.countDown();
        }
      };
      circuit.state.getCircuit().addCircuitListener(expiryListener);
      try {
        circuit.start();
        circuit.initialOutput.awaitHigh();
        SwingUtilities.invokeAndWait(() -> circuit.simulator.setIsRunning(false));
        assertTrue("POR timer should expire while paused", expired.await(5, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> assertEquals(Value.TRUE, circuit.state.getValue(OUTPUT)));
        assertFalse("The paused simulator must not propagate the change",
            circuit.initialOutput.low.await(150, TimeUnit.MILLISECONDS));
        SwingUtilities.invokeAndWait(() -> circuit.simulator.setIsRunning(true));
        circuit.initialOutput.awaitLow();
      } finally {
        circuit.state.getCircuit().removeCircuitListener(expiryListener);
      }
    }
  }

  @Test
  public void clonedCircuitStateAlsoDropsToLowAfterPorExpires() throws Exception {
    try (var circuit = new PorCircuit()) {
      circuit.start();
      circuit.initialOutput.awaitHigh();
      var cloned = circuit.state.cloneState();
      assertEquals(Value.TRUE, cloned.getValue(OUTPUT));
      circuit.initialOutput.awaitLow();
      cloned.getPropagator().propagate();
      assertEquals(Value.FALSE, cloned.getValue(OUTPUT));
    }
  }

  private static class PorCircuit implements AutoCloseable {
    private final Project project = new Project(LogisimFile.createNew(new Loader(null), null));
    private final Simulator simulator = project.getSimulator();
    private final CircuitState state = project.getCircuitState();
    private final PowerOnReset factory = new PowerOnReset();
    private final AttributeSet attrs = factory.createAttributeSet();
    private final Component component;
    private final Output initialOutput = new Output();
    private final Output movedOutput = new Output();

    PorCircuit() {
      @SuppressWarnings("unchecked")
      var duration = (Attribute<Integer>) attrs.getAttribute("PorHighDuration");
      attrs.setValue(duration, 2);
      component = factory.createComponent(OUTPUT, attrs);
      var circuit = state.getCircuit();
      circuit.SetProject(project);
      var add = new CircuitMutation(circuit);
      add.add(component);
      add.execute();

      simulator.setIsTicking(false);
      simulator.addSimulatorListener(new SimulatorListener() {
        @Override
        public void propagationCompleted(SimulatorEvent event) {
          initialOutput.observe(state.getValue(OUTPUT));
          movedOutput.observe(state.getValue(MOVED_OUTPUT));
        }

        @Override
        public void simulatorStateChanged(SimulatorEvent event) {}

        @Override
        public void tickCompleted(SimulatorEvent event) {}
      });
    }

    void start() {
      simulator.requestPropagate();
    }

    void move() {
      var action = new CircuitMutation(state.getCircuit());
      var replacement = factory.createComponent(MOVED_OUTPUT, attrs);
      var previousState = state.getData(component);
      action.replace(component, replacement);
      action.execute();
      assertSame("Moving should preserve the POR timer", previousState, state.getData(replacement));
      simulator.requestPropagate();
    }

    @Override
    public void close() {
      simulator.shutDown();
    }
  }

  private static class Output {
    private final CountDownLatch high = new CountDownLatch(1);
    private final CountDownLatch low = new CountDownLatch(1);

    void observe(Value value) {
      if (Value.TRUE.equals(value)) high.countDown();
      if (high.getCount() == 0 && Value.FALSE.equals(value)) low.countDown();
    }

    void awaitHigh() {
      await(high, "POR should initially assert its output");
    }

    void awaitLow() {
      await(low, "POR should release its output at expiry");
    }

    private void await(CountDownLatch transition, String message) {
      try {
        assertTrue(message, transition.await(5, TimeUnit.SECONDS));
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError(message, e);
      }
    }
  }
}
