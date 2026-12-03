/* This file is part of LoongSim, distributed under the GNU GPL version 3 or later. */
package com.cburch.logisim.std.memory;

import static org.junit.Assert.assertEquals;

import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.proj.Project;
import org.junit.Test;

public class RegisterMoveTest {
  @Test
  public void movingAnUnclockedRegisterPreservesItsValue() {
    Project project = new Project(LogisimFile.createNew(new Loader(null), null));
    try {
      var state = project.getCircuitState();
      var circuit = state.getCircuit();
      circuit.SetProject(project);
      var factory = new Register();
      var attributes = factory.createAttributeSet();
      attributes.setValue(StdAttr.WIDTH, BitWidth.create(8));
      var register = factory.createComponent(Location.create(100, 100), attributes);
      var add = new CircuitMutation(circuit);
      add.add(register);
      add.execute();
      state.getPropagator().propagate();

      var stored = Value.createKnown(BitWidth.create(8), 0x5a);
      ((RegisterData) state.getData(register)).setValue(stored);
      var moved = factory.createComponent(Location.create(200, 100), (AttributeSet) attributes.clone());
      var move = new CircuitMutation(circuit);
      move.replace(register, moved);
      move.execute();
      state.getPropagator().propagate();

      assertEquals(stored, ((RegisterData) state.getData(moved)).getValue());
    } finally {
      project.getSimulator().shutDown();
    }
  }
}
