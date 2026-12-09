package com.cburch.logisim.gui.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.proj.Action;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.std.wiring.Pin;
import org.junit.Test;

public class SelectionUndoRedoTest {
  @Test
  public void undoThenRedoTwoMovesRestoresExactPositions() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    file.getCircuits().forEach(c -> c.SetProject(proj));
    try {
      Circuit circ = file.getMainCircuit();
      Component a = Pin.FACTORY.createComponent(Location.create(100, 100), Pin.FACTORY.createAttributeSet());
      Component b = Pin.FACTORY.createComponent(Location.create(200, 200), Pin.FACTORY.createAttributeSet());
      CircuitMutation add = new CircuitMutation(circ);
      add.add(a);
      add.add(b);
      proj.doAction(add.toAction(null));

      Selection sel = new Selection(proj, new Canvas(proj));
      sel.add(a);
      proj.doAction(SelectionActions.translate(sel, 50, 0, null));

      sel.clear(null);
      sel.add(b);
      proj.doAction(SelectionActions.translate(sel, 0, 50, null));

      proj.undoAction();
      proj.undoAction();
      proj.redoAction();
      proj.redoAction();

      boolean foundA = false;
      boolean foundB = false;
      for (Component c : circ.getNonWires()) {
        if (c.getLocation().equals(Location.create(150, 100))) foundA = true;
        if (c.getLocation().equals(Location.create(200, 250))) foundB = true;
      }
      assertTrue("Expected A at (150, 100) after undo x2 + redo x2", foundA);
      assertTrue("Expected B at (200, 250) after undo x2 + redo x2", foundB);
      assertEquals(2, circ.getNonWires().size());
    } finally {
      proj.getSimulator().shutDown();
    }
  }

  @Test
  public void undoThenClearSelectionThenRedoStillMovesOriginalComponent() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    file.getCircuits().forEach(c -> c.SetProject(proj));
    try {
      Circuit circ = file.getMainCircuit();
      Component a = Pin.FACTORY.createComponent(Location.create(100, 100), Pin.FACTORY.createAttributeSet());
      CircuitMutation add = new CircuitMutation(circ);
      add.add(a);
      proj.doAction(add.toAction(null));

      Selection sel = new Selection(proj, new Canvas(proj));
      sel.add(a);
      proj.doAction(SelectionActions.translate(sel, 50, 0, null));

      proj.undoAction();
      sel.clear(null);
      proj.redoAction();

      Component only = circ.getNonWires().iterator().next();
      assertEquals(Location.create(150, 100), only.getLocation());
    } finally {
      proj.getSimulator().shutDown();
    }
  }

  @Test
  public void undoThenRedoDuplicateAndDropAnchorsComponent() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    file.getCircuits().forEach(c -> c.SetProject(proj));
    try {
      Circuit circ = file.getMainCircuit();
      Component a = Pin.FACTORY.createComponent(Location.create(100, 100), Pin.FACTORY.createAttributeSet());
      CircuitMutation add = new CircuitMutation(circ);
      add.add(a);
      proj.doAction(add.toAction(null));

      Selection sel = new Selection(proj, new Canvas(proj));
      sel.add(a);
      proj.doAction(SelectionActions.duplicate(sel));
      proj.doAction(SelectionActions.translate(sel, 40, 0, null));
      Action drop = SelectionActions.dropAll(sel);
      if (drop != null) proj.doAction(drop);

      assertEquals(2, circ.getNonWires().size());
      assertTrue(sel.getFloatingComponents().isEmpty());

      proj.undoAction();
      proj.redoAction();

      assertEquals(2, circ.getNonWires().size());
      assertTrue("Expected duplicated component to be anchored after redo", sel.getFloatingComponents().isEmpty());
    } finally {
      proj.getSimulator().shutDown();
    }
  }
}
