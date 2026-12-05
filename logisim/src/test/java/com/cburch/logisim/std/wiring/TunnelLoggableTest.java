package com.cburch.logisim.std.wiring;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.circuit.CircuitState;
import com.cburch.logisim.circuit.Wire;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.gui.log.Loggable;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.proj.Project;
import org.junit.Test;

public class TunnelLoggableTest {
  @Test
  public void tunnelImplementsLoggableAndReadsDrivenValue() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    proj.getSimulator().setIsRunning(false);
    Circuit circuit = file.getMainCircuit();
    CircuitState state = new CircuitState(proj, circuit);

    AttributeSet constAttrs = Constant.FACTORY.createAttributeSet();
    constAttrs.setValue(StdAttr.WIDTH, BitWidth.create(4));
    constAttrs.setValue(Constant.ATTR_VALUE, 0xAL);
    Component driver = Constant.FACTORY.createComponent(Location.create(100, 100), constAttrs);

    AttributeSet tunnelAttrs = Tunnel.FACTORY.createAttributeSet();
    tunnelAttrs.setValue(StdAttr.WIDTH, BitWidth.create(4));
    tunnelAttrs.setValue(StdAttr.LABEL, "PC_BUS");
    Component tunnel = Tunnel.FACTORY.createComponent(Location.create(120, 100), tunnelAttrs);

    AttributeSet unnamedAttrs = Tunnel.FACTORY.createAttributeSet();
    unnamedAttrs.setValue(StdAttr.LABEL, "");
    Component unnamedTunnel =
        Tunnel.FACTORY.createComponent(Location.create(200, 200), unnamedAttrs);

    CircuitMutation mutation = new CircuitMutation(circuit);
    mutation.add(driver);
    mutation.add(tunnel);
    mutation.add(unnamedTunnel);
    mutation.add(Wire.create(Location.create(100, 100), Location.create(120, 100)));
    proj.doAction(mutation.toAction(null));
    state.getPropagator().propagate();

    Loggable loggable = (Loggable) tunnel.getFeature(Loggable.class);
    assertNotNull(loggable);
    assertEquals("PC_BUS", loggable.getLogName(null));
    assertEquals(Value.createKnown(BitWidth.create(4), 0xA), loggable.getLogValue(state, null));

    Loggable unnamedLoggable = (Loggable) unnamedTunnel.getFeature(Loggable.class);
    assertNotNull(unnamedLoggable);
    assertNull(unnamedLoggable.getLogName(null));
  }
}
