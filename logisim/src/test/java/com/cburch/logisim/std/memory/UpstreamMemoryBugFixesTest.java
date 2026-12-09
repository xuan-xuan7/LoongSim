package com.cburch.logisim.std.memory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.circuit.CircuitState;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.tools.SetAttributeAction;
import org.junit.Test;

public class UpstreamMemoryBugFixesTest {
  @Test
  public void ramUpdatesAddressPortWidthAndOutputsUnknownOnFloatingAddress() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    try {
      proj.getSimulator().setIsRunning(false);
      Ram ram = new Ram();
      AttributeSet attrs = ram.createAttributeSet();
      attrs.setValue(Mem.DATA_ATTR, BitWidth.create(64));
      attrs.setValue(Mem.ADDR_ATTR, BitWidth.create(4));
      attrs.setValue(StdAttr.TRIGGER, StdAttr.TRIG_RISING);

      Component ramComp = ram.createComponent(Location.create(100, 100), attrs);
      CircuitMutation mut = new CircuitMutation(file.getMainCircuit());
      mut.add(ramComp);
      proj.doAction(mut.toAction(null));

      // Verify changing ADDR_ATTR updates the address port width
      SetAttributeAction setAddr = new SetAttributeAction(file.getMainCircuit(), null);
      setAddr.set(ramComp, Mem.ADDR_ATTR, BitWidth.create(6));
      proj.doAction(setAddr);
      assertEquals(BitWidth.create(6), ramComp.getEnd(0).getWidth());

      // Floating address should output UNKNOWN, not ERROR
      CircuitState cs = proj.getCircuitState();
      cs.getPropagator().propagate();
      int doutIdx = RamAppearance.getDataOutIndex(0, attrs);
      assertFalse(cs.getInstanceState(ramComp).getPortValue(doutIdx).isErrorValue());
    } finally {
      proj.getSimulator().shutDown();
    }
  }

  @Test
  public void shiftRegisterClassicDrivesLastParallelStage() {
    ShiftRegister sr = new ShiftRegister();
    AttributeSet attrs = sr.createAttributeSet();
    attrs.setValue(StdAttr.APPEARANCE, StdAttr.APPEAR_CLASSIC);
    attrs.setValue(StdAttr.WIDTH, BitWidth.create(1));
    Component srComp = sr.createComponent(Location.create(100, 100), attrs);
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    try {
      proj.getSimulator().setIsRunning(false);
      CircuitMutation mut = new CircuitMutation(file.getMainCircuit());
      mut.add(srComp);
      proj.doAction(mut.toAction(null));
      CircuitState cs = proj.getCircuitState();
      sr.propagate(cs.getInstanceState(srComp));
      // Classic default length=8, parallel=true: last stage parallel out port 6 + 2*7 + 1 = 21
      assertTrue(cs.getInstanceState(srComp).getPortValue(21) != Value.NIL);
    } finally {
      proj.getSimulator().shutDown();
    }
  }
}
