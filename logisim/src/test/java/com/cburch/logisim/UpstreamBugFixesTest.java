package com.cburch.logisim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.circuit.CircuitState;
import com.cburch.logisim.circuit.Wire;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.comp.ComponentFactory;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.gui.hex.HexFile;
import com.cburch.logisim.instance.InstanceDataSingleton;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.std.gates.Gates;
import com.cburch.logisim.std.io.HexDigit;
import com.cburch.logisim.std.memory.Counter;
import com.cburch.logisim.std.memory.MemContents;
import com.cburch.logisim.std.ttl.Ttl74165;
import com.cburch.logisim.std.ttl.Ttl74175;
import com.cburch.logisim.std.wiring.Pin;
import com.cburch.logisim.test.ComponentState;
import com.cburch.logisim.tools.AddTool;
import org.junit.Test;

public class UpstreamBugFixesTest {
  @Test
  public void wireIteratorTerminatesOnReversedOffGridWire() {
    Wire w = Wire.create(Location.create(105, 100), Location.create(50, 100));
    int count = 0;
    for (Location loc : w) {
      count++;
      assertTrue("WireIterator infinite loop detected", count < 100);
    }
    assertTrue(count > 0 && count < 20);
  }

  @Test
  public void hexFileParses64BitUnsignedWordWithBit63Set() throws Exception {
    MemContents mc = HexFile.parseFromCircFile("8000000000000000 2*ffffffffffffffff", 4, 64);
    assertEquals(0x8000000000000000L, mc.get(0));
    assertEquals(0xffffffffffffffffL, mc.get(1));
    assertEquals(0xffffffffffffffffL, mc.get(2));
  }

  @Test
  public void hexDigitBlankOnUnknownAndDashOnError() {
    HexDigit hexDigit = new HexDigit();
    ComponentState state = new ComponentState(hexDigit, hexDigit.createAttributeSet());
    state.drive(0, Value.createUnknown(BitWidth.create(4))).propagate();
    InstanceDataSingleton dataUnknown = (InstanceDataSingleton) state.getData();
    assertEquals(0, ((Integer) dataUnknown.getValue()).intValue());

    state.drive(0, Value.createError(BitWidth.create(4))).propagate();
    InstanceDataSingleton dataError = (InstanceDataSingleton) state.getData();
    assertEquals(64, ((Integer) dataError.getValue()).intValue());
  }

  @Test
  public void ttl74175ClearsOnActiveLowAnd74165LoadsAsynchronously() {
    Ttl74175 ttl175 = new Ttl74175();
    ComponentState s175 = new ComponentState(ttl175, ttl175.createAttributeSet());
    s175.drive(0, Value.TRUE)
        .drive(7, Value.FALSE)
        .drive(3, Value.TRUE)
        .drive(4, Value.FALSE)
        .drive(10, Value.FALSE)
        .drive(11, Value.FALSE)
        .propagate();
    s175.drive(7, Value.TRUE).propagate();
    assertEquals(Value.TRUE, s175.getPortValue(1));
    s175.drive(0, Value.FALSE).propagate();
    assertEquals(Value.FALSE, s175.getPortValue(1));

    Ttl74165 ttl165 = new Ttl74165();
    ComponentState s165 = new ComponentState(ttl165, ttl165.createAttributeSet());
    s165.drive(0, Value.FALSE)
        .drive(5, Value.TRUE)
        .drive(4, Value.FALSE)
        .drive(3, Value.FALSE)
        .drive(2, Value.FALSE)
        .drive(12, Value.FALSE)
        .drive(11, Value.FALSE)
        .drive(10, Value.FALSE)
        .drive(9, Value.FALSE)
        .drive(1, Value.FALSE)
        .drive(13, Value.FALSE)
        .propagate();
    assertEquals(Value.TRUE, s165.getPortValue(7));
  }

  @Test
  public void counterDoesNotThrowNpeOnUndefinedState() {
    Counter counter = new Counter();
    AttributeSet attrs = counter.createAttributeSet();
    attrs.setValue(StdAttr.WIDTH, BitWidth.create(4));
    ComponentState state = new ComponentState(counter, attrs);
    state.drive(3, Value.FALSE)
        .drive(4, Value.FALSE)
        .drive(6, Value.TRUE)
        .drive(5, Value.TRUE)
        .drive(2, Value.FALSE)
        .propagate();
    state.drive(2, Value.TRUE).propagate();
    assertTrue(state.getPortValue(0).isFullyDefined());
  }

  @Test
  public void controlledBufferFloatingControlRespectsUndefinedAndPinPullUpPreservesError() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    try {
      proj.getSimulator().setIsRunning(false);
      ComponentFactory buf = ((AddTool) new Gates().getTool("Controlled Buffer")).getFactory();
      Component bufComp = buf.createComponent(Location.create(100, 100), buf.createAttributeSet());
      CircuitMutation mut = new CircuitMutation(file.getMainCircuit());
      mut.add(bufComp);
      proj.doAction(mut.toAction(null));
      CircuitState cs = proj.getCircuitState();
      cs.getPropagator().propagate();
      assertFalse(cs.getInstanceState(bufComp).getPortValue(0).isErrorValue());

      AttributeSet pinAttrs = Pin.FACTORY.createAttributeSet();
      pinAttrs.setValue(Pin.ATTR_TYPE, Boolean.FALSE);
      pinAttrs.setValue(Pin.ATTR_PULL, Pin.PULL_UP);
      Component pinComp = Pin.FACTORY.createComponent(Location.create(200, 100), pinAttrs);
      CircuitMutation mut2 = new CircuitMutation(file.getMainCircuit());
      mut2.add(pinComp);
      proj.doAction(mut2.toAction(null));
      Pin.FACTORY.setValue(cs.getInstanceState(pinComp), Value.ERROR);
      assertEquals(Value.ERROR, Pin.FACTORY.getValue(cs.getInstanceState(pinComp)));
    } finally {
      proj.getSimulator().shutDown();
    }
  }
}
