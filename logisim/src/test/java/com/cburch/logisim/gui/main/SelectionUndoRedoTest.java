package com.cburch.logisim.gui.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.LogisimVersion;
import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.circuit.CircuitState;
import com.cburch.logisim.circuit.SplitterAttributes;
import com.cburch.logisim.circuit.SplitterFactory;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.comp.ComponentDrawContext;
import com.cburch.logisim.comp.ComponentFactory;
import com.cburch.logisim.data.Attribute;
import com.cburch.logisim.data.AttributeSet;
import com.cburch.logisim.data.BitWidth;
import com.cburch.logisim.data.Bounds;
import com.cburch.logisim.data.Direction;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.data.Value;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.instance.Instance;
import com.cburch.logisim.instance.InstancePainter;
import com.cburch.logisim.instance.InstanceState;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.proj.Action;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.std.Builtin;
import com.cburch.logisim.std.arith.Adder;
import com.cburch.logisim.std.arith.Subtractor;
import com.cburch.logisim.std.gates.Gates;
import com.cburch.logisim.std.memory.SimpleCounter;
import com.cburch.logisim.std.wiring.Pin;
import com.cburch.logisim.tools.AddTool;
import com.cburch.logisim.tools.Library;
import com.cburch.logisim.tools.SelectTool;
import com.cburch.logisim.tools.Tool;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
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

  private static void checkAllFactoriesInLibrary(
      Library lib, ComponentDrawContext ctx, Graphics2D g) {
    for (Tool t : lib.getTools()) {
      if (t instanceof AddTool) {
        ComponentFactory factory = ((AddTool) t).getFactory();
        AttributeSet attrs = factory.createAttributeSet();
        Graphics2D gDup = (Graphics2D) g.create();
        try {
          ctx.setGraphics(gDup);
          factory.drawGhost(ctx, Color.BLUE, 100, 100, attrs);
        } finally {
          gDup.dispose();
        }
      }
    }
    for (Library sub : lib.getLibraries()) {
      checkAllFactoriesInLibrary(sub, ctx, g);
    }
  }

  @Test
  public void allBuiltinFactoriesDrawGhostWithoutException() {
    BufferedImage img = new BufferedImage(400, 400, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = img.createGraphics();
    try {
      Circuit circ = new Circuit("ghost_test", null, null);
      CircuitState cs = new CircuitState(null, circ);
      ComponentDrawContext ctx = new ComponentDrawContext(null, circ, cs, g, g, false);
      checkAllFactoriesInLibrary(new Builtin(), ctx, g);
    } finally {
      g.dispose();
    }
  }

  @Test
  public void adderSubtractorSimpleCounterAndNullCompDrawBoundsSucceedInGhostMode() {
    BufferedImage img = new BufferedImage(400, 400, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = img.createGraphics();
    try {
      Circuit circ = new Circuit("ghost_test_specific", null, null);
      CircuitState cs = new CircuitState(null, circ);
      ComponentDrawContext ctx = new ComponentDrawContext(null, circ, cs, g, g, false);

      Adder adder = new Adder();
      Subtractor subtractor = new Subtractor();
      SimpleCounter simpleCounter = new SimpleCounter();
      for (boolean spacious : new boolean[] {false, true}) {
        AttributeSet adderAttrs = adder.createAttributeSet();
        @SuppressWarnings("unchecked")
        Attribute<Boolean> adderSpacious = (Attribute<Boolean>) adderAttrs.getAttribute("spacious");
        if (adderSpacious != null) adderAttrs.setValue(adderSpacious, spacious);
        adder.drawGhost(ctx, Color.BLUE, 120, 120, adderAttrs);

        AttributeSet subAttrs = subtractor.createAttributeSet();
        @SuppressWarnings("unchecked")
        Attribute<Boolean> subSpacious = (Attribute<Boolean>) subAttrs.getAttribute("spacious");
        if (subSpacious != null) subAttrs.setValue(subSpacious, spacious);
        subtractor.drawGhost(ctx, Color.BLUE, 160, 160, subAttrs);
      }

      AttributeSet ctrAttrs = simpleCounter.createAttributeSet();
      simpleCounter.drawGhost(ctx, Color.BLUE, 200, 200, ctrAttrs);

      InstancePainter painter = new InstancePainter(ctx, null) {
        @Override
        public com.cburch.logisim.data.Bounds getBounds() {
          return com.cburch.logisim.data.Bounds.create(0, 0, 40, 40);
        }
      };
      painter.drawBounds();
    } finally {
      g.dispose();
    }
  }

  @Test
  public void redoActionUpdatesFileDirtyAndIgnoresNonModifyingCopy() {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    file.getCircuits().forEach(c -> c.SetProject(proj));
    try {
      Circuit circ = file.getMainCircuit();
      Component a = Pin.FACTORY.createComponent(Location.create(100, 100), Pin.FACTORY.createAttributeSet());
      CircuitMutation add = new CircuitMutation(circ);
      add.add(a);
      proj.doAction(add.toAction(null));
      proj.setFileAsClean();
      assertTrue(!proj.isFileDirty());

      Selection sel = new Selection(proj, new Canvas(proj));
      sel.add(a);
      proj.doAction(SelectionActions.copy(sel));
      assertTrue(!proj.isFileDirty());
      proj.undoAction();
      proj.redoAction();
      assertTrue("Copy redo must not mark file dirty", !proj.isFileDirty());

      proj.doAction(SelectionActions.translate(sel, 20, 0, null));
      assertTrue(proj.isFileDirty());
      proj.undoAction();
      assertTrue(!proj.isFileDirty());
      proj.redoAction();
      assertTrue("Translate redo must restore dirty flag", proj.isFileDirty());
    } finally {
      proj.getSimulator().shutDown();
    }
  }

  @Test
  public void cutAndCopyRedoPreserveOriginalClipboardWhenSelectionChanges() {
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
      proj.doAction(SelectionActions.cut(sel));
      assertEquals(1, Clipboard.get().getComponents().size());

      proj.undoAction();
      sel.clear(null);
      sel.add(b);
      proj.redoAction();

      assertEquals(1, Clipboard.get().getComponents().size());
      Component clipped = Clipboard.get().getComponents().iterator().next();
      assertEquals(Location.create(100, 100), clipped.getLocation());
    } finally {
      proj.getSimulator().shutDown();
    }
  }

  @Test
  public void controlledInverterWideBoundsMatch24pxCrossAxisOnAllFacings() {
    com.cburch.logisim.comp.ComponentFactory factory = null;
    for (Tool t : new Gates().getTools()) {
      if (t instanceof AddTool && "Controlled Inverter".equals(((AddTool) t).getFactory().getName())) {
        factory = ((AddTool) t).getFactory();
        break;
      }
    }
    assertTrue("Controlled Inverter factory not found", factory != null);
    for (Direction dir :
        new Direction[] {Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH}) {
      AttributeSet attrs = factory.createAttributeSet();
      attrs.setValue(StdAttr.FACING, dir);
      Bounds bds = factory.getOffsetBounds(attrs);
      if (dir == Direction.EAST || dir == Direction.WEST) {
        assertEquals("Height for " + dir, 24, bds.getHeight());
      } else {
        assertEquals("Width for " + dir, 24, bds.getWidth());
      }
    }
  }

  @Test
  public void selectToolDeselectResetsRectSelectStateToIdle() throws Exception {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    file.getCircuits().forEach(c -> c.SetProject(proj));
    try {
      Canvas canvas = new Canvas(proj);
      SelectTool tool = new SelectTool();
      Field stateField = SelectTool.class.getDeclaredField("state");
      stateField.setAccessible(true);
      stateField.setInt(tool, 2); // RECT_SELECT
      assertEquals(Cursor.CROSSHAIR_CURSOR, tool.getCursor().getType());

      tool.deselect(canvas);
      assertEquals(Cursor.DEFAULT_CURSOR, tool.getCursor().getType());
    } finally {
      proj.getSimulator().shutDown();
    }
  }

  @Test
  public void pinPokerNonTristateDoesNotCorruptUnrelatedBits() throws Exception {
    LogisimFile file = LogisimFile.createNew(new Loader(null), null);
    Project proj = new Project(file);
    file.getCircuits().forEach(c -> c.SetProject(proj));
    try {
      Circuit circ = file.getMainCircuit();
      AttributeSet attrs = Pin.FACTORY.createAttributeSet();
      attrs.setValue(StdAttr.WIDTH, BitWidth.create(4));
      attrs.setValue(Pin.ATTR_TRISTATE, Boolean.FALSE);
      Component comp = Pin.FACTORY.createComponent(Location.create(100, 100), attrs);
      CircuitMutation add = new CircuitMutation(circ);
      add.add(comp);
      proj.doAction(add.toAction(null));

      CircuitState cs = proj.getCircuitState();
      Pin.FACTORY.setValue(
          cs.getInstanceState(comp),
          Value.create(new Value[] {Value.FALSE, Value.FALSE, Value.FALSE, Value.UNKNOWN}));
      Pin.PinPoker poker = new Pin.PinPoker();
      Method handleBitPress =
          Pin.PinPoker.class.getDeclaredMethod(
              "handleBitPress",
              InstanceState.class,
              int.class,
              com.cburch.logisim.circuit.RadixOption.class,
              java.awt.Component.class,
              char.class);
      handleBitPress.setAccessible(true);
      handleBitPress.invoke(
          poker,
          cs.getInstanceState(comp),
          0,
          com.cburch.logisim.circuit.RadixOption.RADIX_2,
          null,
          (char) 0);

      Value updated = Pin.FACTORY.getValue(cs.getInstanceState(comp));
      assertEquals(Value.TRUE, updated.get(0));
      assertEquals(Value.UNKNOWN, updated.get(3));
    } finally {
      proj.getSimulator().shutDown();
    }
  }

  @Test
  public void splitterNewDefaultIsSpaciousWhileLegacyCircKeepsOriginalCoordinates() throws Exception {
    AttributeSet fresh = SplitterFactory.instance.createAttributeSet();
    assertEquals(Integer.valueOf(2), fresh.getValue(SplitterAttributes.ATTR_SPACING));
    assertEquals(Boolean.TRUE, fresh.getValue(SplitterAttributes.ATTR_SPACIOUS));
    Component newComp = SplitterFactory.instance.createComponent(Location.create(100, 100), fresh);
    assertEquals(Location.create(130, 70), newComp.getEnd(1).getLocation());

    LogisimVersion oldVer = LogisimVersion.get(3, 3, 6);
    assertEquals(
        Integer.valueOf(1),
        SplitterFactory.instance.getDefaultAttributeValue(SplitterAttributes.ATTR_SPACING, oldVer));
    assertEquals(
        Boolean.FALSE,
        SplitterFactory.instance.getDefaultAttributeValue(SplitterAttributes.ATTR_SPACIOUS, oldVer));

    String xml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<project source=\"3.3.6\" version=\"1.0\">\n"
            + "  <lib desc=\"#Wiring\" name=\"0\"/>\n"
            + "  <circuit name=\"main\">\n"
            + "    <comp lib=\"0\" loc=\"(100,100)\" name=\"Splitter\"/>\n"
            + "  </circuit>\n"
            + "</project>\n";
    Loader loader = new Loader(null);
    LogisimFile loaded =
        loader.openLogisimFile(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    Component legacyComp = loaded.getMainCircuit().getNonWires().iterator().next();
    assertEquals(Integer.valueOf(1), legacyComp.getAttributeSet().getValue(SplitterAttributes.ATTR_SPACING));
    assertEquals(Boolean.FALSE, legacyComp.getAttributeSet().getValue(SplitterAttributes.ATTR_SPACIOUS));
    assertEquals(Location.create(120, 80), legacyComp.getEnd(1).getLocation());
  }
}
