package com.cburch.logisim.circuit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.comp.Component;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Direction;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.instance.InstanceDataSingleton;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.std.gates.Gates;
import com.cburch.logisim.std.io.Button;
import com.cburch.logisim.std.wiring.Clock;
import com.cburch.logisim.std.wiring.Constant;
import com.cburch.logisim.std.wiring.Pin;
import com.cburch.logisim.std.wiring.PullResistor;
import com.cburch.logisim.std.wiring.Tunnel;
import com.cburch.logisim.tools.AddTool;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class PropagatorRewriteTest {
  @Test
  public void propagates32BitBusThroughNestedSubcircuitAndSupportsCloneReset() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    proj.getSimulator().setIsRunning(false);

    Circuit sub = new Circuit("pass32", file, proj);
    file.addCircuit(sub);

    AttributeSet inAttrs = Pin.FACTORY.createAttributeSet();
    inAttrs.setValue(StdAttr.WIDTH, BitWidth.create(32));
    inAttrs.setValue(Pin.ATTR_TYPE, Boolean.FALSE);
    inAttrs.setValue(StdAttr.FACING, Direction.EAST);
    Component subIn = Pin.FACTORY.createComponent(Location.create(100, 100), inAttrs);

    AttributeSet outAttrs = Pin.FACTORY.createAttributeSet();
    outAttrs.setValue(StdAttr.WIDTH, BitWidth.create(32));
    outAttrs.setValue(Pin.ATTR_TYPE, Boolean.TRUE);
    outAttrs.setValue(StdAttr.FACING, Direction.WEST);
    Component subOut = Pin.FACTORY.createComponent(Location.create(200, 100), outAttrs);

    CircuitMutation subMut = new CircuitMutation(sub);
    subMut.add(subIn);
    subMut.add(subOut);
    subMut.add(Wire.create(Location.create(100, 100), Location.create(200, 100)));
    proj.doAction(subMut.toAction(null));

    Circuit main = file.getMainCircuit();
    AttributeSet constAttrs = Constant.FACTORY.createAttributeSet();
    constAttrs.setValue(StdAttr.WIDTH, BitWidth.create(32));
    constAttrs.setValue(Constant.ATTR_VALUE, 0x1234ABCDL);
    Component driver = Constant.FACTORY.createComponent(Location.create(100, 100), constAttrs);

    SubcircuitFactory subFact = sub.getSubcircuitFactory();
    Component subComp = subFact.createComponent(Location.create(200, 100), subFact.createAttributeSet());
    Location inPort = subComp.getEnd(0).getLocation();
    Location outPort = subComp.getEnd(1).getLocation();

    AttributeSet mainOutAttrs = Pin.FACTORY.createAttributeSet();
    mainOutAttrs.setValue(StdAttr.WIDTH, BitWidth.create(32));
    mainOutAttrs.setValue(Pin.ATTR_TYPE, Boolean.TRUE);
    mainOutAttrs.setValue(StdAttr.FACING, Direction.WEST);
    Component mainOut = Pin.FACTORY.createComponent(Location.create(300, outPort.getY()), mainOutAttrs);

    CircuitMutation mainMut = new CircuitMutation(main);
    mainMut.add(driver);
    mainMut.add(subComp);
    mainMut.add(mainOut);
    mainMut.add(Wire.create(Location.create(100, 100), inPort));
    mainMut.add(Wire.create(outPort, Location.create(300, outPort.getY())));
    proj.doAction(mainMut.toAction(null));

    CircuitState root = proj.getCircuitState();
    root.getPropagator().propagate();
    assertFalse(root.getPropagator().isOscillating());
    assertEquals(
        Value.createKnown(BitWidth.create(32), 0x1234ABCDL),
        root.getValue(Location.create(300, outPort.getY())));

    CircuitState cloned = root.cloneState();
    cloned.getPropagator().propagate();
    assertEquals(
        Value.createKnown(BitWidth.create(32), 0x1234ABCDL),
        cloned.getValue(Location.create(300, outPort.getY())));

    cloned.getPropagator().reset();
    cloned.getPropagator().propagate();
    assertEquals(
        Value.createKnown(BitWidth.create(32), 0x1234ABCDL),
        cloned.getValue(Location.create(300, outPort.getY())));
    proj.getSimulator().shutDown();
  }

  @Test
  public void detectsCombinationalOscillation() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    proj.getSimulator().setIsRunning(false);
    Circuit main = file.getMainCircuit();

    AddTool notTool = (AddTool) new Gates().getTool("NOT Gate");
    AttributeSet notAttrs = notTool.getFactory().createAttributeSet();
    Component notGate = notTool.getFactory().createComponent(Location.create(150, 100), notAttrs);
    Location outLoc = notGate.getEnd(0).getLocation();
    Location inLoc = notGate.getEnd(1).getLocation();

    Component pull =
        PullResistor.FACTORY.createComponent(
            Location.create(180, 100), PullResistor.FACTORY.createAttributeSet());

    CircuitMutation mut = new CircuitMutation(main);
    mut.add(notGate);
    mut.add(pull);
    mut.add(Wire.create(outLoc, Location.create(180, 100)));
    mut.add(Wire.create(Location.create(180, 100), Location.create(180, 140)));
    mut.add(Wire.create(Location.create(180, 140), Location.create(80, 140)));
    mut.add(Wire.create(Location.create(80, 140), Location.create(80, inLoc.getY())));
    mut.add(Wire.create(Location.create(80, inLoc.getY()), inLoc));
    proj.doAction(mut.toAction(null));

    Propagator prop = proj.getCircuitState().getPropagator();
    prop.propagate();
    assertTrue(prop.isOscillating());
    proj.getSimulator().shutDown();
  }

  @Test
  public void clonedStatePreservesDirtySubcircuitPropagation() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    proj.getSimulator().setIsRunning(false);

    Circuit sub = new Circuit("sub", file, proj);
    file.addCircuit(sub);
    Button btnFactory = new Button();
    AttributeSet btnAttrs = btnFactory.createAttributeSet();
    btnAttrs.setValue(StdAttr.FACING, Direction.EAST);
    Component subBtn = btnFactory.createComponent(Location.create(100, 100), btnAttrs);

    AttributeSet outAttrs = Pin.FACTORY.createAttributeSet();
    outAttrs.setValue(Pin.ATTR_TYPE, Boolean.TRUE);
    outAttrs.setValue(StdAttr.FACING, Direction.WEST);
    Component subOut = Pin.FACTORY.createComponent(Location.create(200, 100), outAttrs);

    CircuitMutation subMut = new CircuitMutation(sub);
    subMut.add(subBtn);
    subMut.add(subOut);
    subMut.add(Wire.create(Location.create(100, 100), Location.create(200, 100)));
    proj.doAction(subMut.toAction(null));

    Circuit main = file.getMainCircuit();
    SubcircuitFactory subFact = sub.getSubcircuitFactory();
    Component subComp = subFact.createComponent(Location.create(200, 100), subFact.createAttributeSet());
    CircuitMutation mainMut = new CircuitMutation(main);
    mainMut.add(subComp);
    proj.doAction(mainMut.toAction(null));

    CircuitState root = proj.getCircuitState();
    root.getPropagator().propagate();

    // Dirty only the subcircuit state while parent remains clean
    CircuitState subState = (CircuitState) root.getData(subComp);
    subState.setData(subBtn, new InstanceDataSingleton(Value.TRUE));
    subState.markComponentAsDirty(subBtn);

    CircuitState cloned = root.cloneState();
    cloned.getPropagator().propagate();

    CircuitState clonedSub = (CircuitState) cloned.getData(subComp);
    assertEquals(Value.TRUE, clonedSub.getValue(Location.create(200, 100)));
    proj.getSimulator().shutDown();
  }

  @Test
  public void subcircuitBundleMapVoidPropagatesThroughCleanParent() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    proj.getSimulator().setIsRunning(false);

    Circuit sub = new Circuit("tunnelSub", file, proj);
    file.addCircuit(sub);

    AttributeSet constAttrs = Constant.FACTORY.createAttributeSet();
    constAttrs.setValue(Constant.ATTR_VALUE, 1L);
    Component c = Constant.FACTORY.createComponent(Location.create(100, 100), constAttrs);

    AttributeSet t1Attrs = Tunnel.FACTORY.createAttributeSet();
    t1Attrs.setValue(StdAttr.LABEL, "SIG");
    Component t1 = Tunnel.FACTORY.createComponent(Location.create(120, 100), t1Attrs);

    AttributeSet t2Attrs = Tunnel.FACTORY.createAttributeSet();
    t2Attrs.setValue(StdAttr.LABEL, "OTHER");
    Component t2 = Tunnel.FACTORY.createComponent(Location.create(200, 100), t2Attrs);

    AttributeSet outAttrs = Pin.FACTORY.createAttributeSet();
    outAttrs.setValue(Pin.ATTR_TYPE, Boolean.TRUE);
    outAttrs.setValue(StdAttr.FACING, Direction.WEST);
    Component subOut = Pin.FACTORY.createComponent(Location.create(220, 100), outAttrs);

    CircuitMutation subMut = new CircuitMutation(sub);
    subMut.add(c);
    subMut.add(t1);
    subMut.add(t2);
    subMut.add(subOut);
    subMut.add(Wire.create(Location.create(100, 100), Location.create(120, 100)));
    subMut.add(Wire.create(Location.create(200, 100), Location.create(220, 100)));
    proj.doAction(subMut.toAction(null));

    Circuit main = file.getMainCircuit();
    SubcircuitFactory subFact = sub.getSubcircuitFactory();
    Component subComp = subFact.createComponent(Location.create(200, 100), subFact.createAttributeSet());
    CircuitMutation mainMut = new CircuitMutation(main);
    mainMut.add(subComp);
    proj.doAction(mainMut.toAction(null));

    CircuitState root = proj.getCircuitState();
    root.getPropagator().propagate();
    CircuitState subState = (CircuitState) root.getData(subComp);
    assertEquals(Value.UNKNOWN, subState.getValue(Location.create(220, 100)));

    // Rename tunnel t2 to SIG via attribute change (voids sub.wires bundle map without marking root dirty)
    t2.getAttributeSet().setValue(StdAttr.LABEL, "SIG");
    root.getPropagator().propagate();
    assertEquals(Value.TRUE, subState.getValue(Location.create(220, 100)));
    proj.getSimulator().shutDown();
  }

  @Test
  public void nullKeyAndNullSubstateDetachSafe() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    proj.getSimulator().setIsRunning(false);

    Circuit sub = new Circuit("detachSub", file, proj);
    file.addCircuit(sub);
    SubcircuitFactory subFact = sub.getSubcircuitFactory();
    Component subComp = subFact.createComponent(Location.create(100, 100), subFact.createAttributeSet());
    CircuitMutation mut = new CircuitMutation(file.getMainCircuit());
    mut.add(subComp);
    proj.doAction(mut.toAction(null));

    CircuitState root = proj.getCircuitState();
    root.getPropagator().propagate();
    assertFalse(root.containsKey(null));
    assertEquals(null, root.getData(null));
    assertEquals(Value.UNKNOWN, root.getValue(null));

    assertEquals(1, root.getSubstates().size());
    root.setData(subComp, null);
    assertEquals(0, root.getSubstates().size());
    proj.getSimulator().shutDown();
  }

  @Test
  public void manualTickDoesNotDropBeyondSixteenAndHighFreqExceeds1024() throws Exception {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    Simulator sim = proj.getSimulator();
    Circuit main = file.getMainCircuit();
    Component clk = Clock.FACTORY.createComponent(Location.create(100, 100), Clock.FACTORY.createAttributeSet());
    CircuitMutation mut = new CircuitMutation(main);
    mut.add(clk);
    proj.doAction(mut.toAction(null));

    AtomicInteger tickEvents = new AtomicInteger(0);
    CountDownLatch latch = new CountDownLatch(1);
    sim.addSimulatorListener(
        new SimulatorListener() {
          @Override
          public void propagationCompleted(SimulatorEvent e) {}

          @Override
          public void simulatorStateChanged(SimulatorEvent e) {}

          @Override
          public void tickCompleted(SimulatorEvent e) {
            if (tickEvents.incrementAndGet() >= 40) {
              latch.countDown();
            }
          }
        });

    sim.setIsTicking(false);
    sim.setIsRunning(true);
    sim.tick(40);
    assertTrue("Expected all 40 manual ticks to complete", latch.await(3, TimeUnit.SECONDS));

    sim.setTickFrequency(2000.0);
    assertEquals(2000.0, sim.getTickFrequency(), 0.001);

    sim.setTickFrequency(4096.0);
    tickEvents.set(0);
    sim.setIsTicking(true);
    Thread.sleep(300);
    sim.setIsTicking(false);
    int measured = tickEvents.get();
    // Old cap on Windows was ~1024/s (~307 in 300ms); with 256-batching 4096Hz should easily exceed 600 in 300ms
    assertTrue("Expected > 600 ticks in 300ms at 4096Hz, got " + measured, measured > 600);
    sim.shutDown();
  }
}
