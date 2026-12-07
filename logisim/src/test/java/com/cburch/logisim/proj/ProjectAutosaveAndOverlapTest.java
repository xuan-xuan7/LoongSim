package com.cburch.logisim.proj;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.Direction;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.std.gates.Gates;
import com.cburch.logisim.std.wiring.Pin;
import com.cburch.logisim.std.wiring.Tunnel;
import com.cburch.logisim.tools.AddTool;
import com.cburch.logisim.tools.Tool;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

public class ProjectAutosaveAndOverlapTest {
  @Test
  public void detectsDuplicateComponentAtSameLocationOnlyForSameFactory() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    Circuit circuit = file.getMainCircuit();

    Tool andTool = new Gates().getTool("AND Gate");
    Component existingAnd =
        ((AddTool) andTool)
            .getFactory()
            .createComponent(Location.create(100, 100), ((AddTool) andTool).getFactory().createAttributeSet());
    CircuitMutation mutation = new CircuitMutation(circuit);
    mutation.add(existingAnd);
    proj.doAction(mutation.toAction(null));

    Component duplicateAnd =
        ((AddTool) andTool)
            .getFactory()
            .createComponent(Location.create(100, 100), ((AddTool) andTool).getFactory().createAttributeSet());
    Component tunnelAtSameSpot =
        Tunnel.FACTORY.createComponent(Location.create(100, 100), Tunnel.FACTORY.createAttributeSet());
    Component otherPin =
        Pin.FACTORY.createComponent(Location.create(140, 100), Pin.FACTORY.createAttributeSet());

    assertTrue(circuit.hasDuplicateAtLocation(duplicateAnd));
    assertFalse(circuit.hasDuplicateAtLocation(tunnelAtSameSpot));
    assertFalse(circuit.hasDuplicateAtLocation(otherPin));
  }

  @Test
  public void autosaveWritesAndDeletesBackupForDirtyProject() throws Exception {
    File tempDir = Files.createTempDirectory("loongsim-autosave-test").toFile();
    File mainFile = new File(tempDir, "cpu.circ");
    Loader loader =
        new Loader(null) {
          @Override
          public void showError(String description) {
            throw new AssertionError("Loader error: " + description);
          }
        };
    LogisimFile file = LogisimFile.createNew(loader, null);
    file.addLibrary(loader.getBuiltin().getLibrary("Wiring"));
    assertTrue(loader.saveAutosave(file, mainFile, mainFile));
    loader.setMainFile(mainFile);

    Project proj = new Project(file);
    assertFalse(ProjectAutosave.writeAutosave(proj));

    CircuitMutation mutation = new CircuitMutation(file.getMainCircuit());
    mutation.add(Pin.FACTORY.createComponent(Location.create(80, 80), Pin.FACTORY.createAttributeSet()));
    proj.doAction(mutation.toAction(null));

    assertTrue(proj.isFileDirty());
    assertTrue(ProjectAutosave.writeAutosave(proj));

    File autosaveFile = ProjectAutosave.getAutosaveFile(mainFile);
    assertTrue(autosaveFile.exists());
    assertTrue(autosaveFile.length() > 0);

    ProjectAutosave.deleteAutosave(mainFile);
    assertFalse(autosaveFile.exists());

    mainFile.delete();
    tempDir.delete();
  }

  @Test
  public void autosaveWorksForRelativeFilePath() {
    File relative = new File("relative_test.circ");
    File autosave = ProjectAutosave.getAutosaveFile(relative);
    assertNotNull(autosave);
    assertTrue(autosave.getName().equals(".relative_test.circ.autosave.circ"));
  }

  @Test
  public void oppositeFacingTunnelsAtSameLocationAreAllowedWhileIdenticalBoundsBlocked() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    try {
      Circuit circuit = file.getMainCircuit();
      AttributeSet eastAttrs = Tunnel.FACTORY.createAttributeSet();
      eastAttrs.setValue(StdAttr.FACING, Direction.EAST);
      eastAttrs.setValue(StdAttr.LABEL, "A");
      Component eastTunnel = Tunnel.FACTORY.createComponent(Location.create(100, 100), eastAttrs);

      CircuitMutation mut = new CircuitMutation(circuit);
      mut.add(eastTunnel);
      proj.doAction(mut.toAction(null));

      AttributeSet westAttrs = Tunnel.FACTORY.createAttributeSet();
      westAttrs.setValue(StdAttr.FACING, Direction.WEST);
      westAttrs.setValue(StdAttr.LABEL, "B");
      Component westTunnel = Tunnel.FACTORY.createComponent(Location.create(100, 100), westAttrs);

      AttributeSet sameAttrs = Tunnel.FACTORY.createAttributeSet();
      sameAttrs.setValue(StdAttr.FACING, Direction.EAST);
      sameAttrs.setValue(StdAttr.LABEL, "C");
      Component sameTunnel = Tunnel.FACTORY.createComponent(Location.create(100, 100), sameAttrs);

      assertFalse(circuit.hasDuplicateAtLocation(westTunnel));
      assertTrue(circuit.hasDuplicateAtLocation(sameTunnel));
    } finally {
      proj.getSimulator().shutDown();
    }
  }
}
