/* This file is part of LoongSim, distributed under the GNU GPL version 3 or later. */
package com.cburch.logisim.gui.appear;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.cburch.draw.actions.ModelMoveHandleAction;
import com.cburch.draw.canvas.Canvas;
import com.cburch.draw.model.Drawing;
import com.cburch.draw.model.HandleGesture;
import com.cburch.draw.shapes.Line;
import com.cburch.draw.shapes.Poly;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.gui.menu.LogisimMenuBar;
import com.cburch.logisim.proj.Project;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.Test;

public class AppearanceEditingTest {
  @Test
  public void movedPolygonAndPolylineVerticesCanBeUndoneAndRedone() {
    var start = Location.create(40, 40);
    var moved = Location.create(60, 60);
    for (boolean closed : new boolean[] {true, false}) {
      var poly = new Poly(closed, List.of(start, Location.create(100, 40), Location.create(70, 100)));
      var model = new Drawing();
      model.addObjects(0, List.of(poly));
      var gesture = new HandleGesture(poly.getHandles(null).get(0), 20, 20, 0);
      var action = new ModelMoveHandleAction(model, gesture);

      action.doIt();
      assertEquals(moved, poly.getHandles(null).get(0).getLocation());
      action.undo();
      assertEquals(start, poly.getHandles(null).get(0).getLocation());
      action.doIt();
      assertEquals(moved, poly.getHandles(null).get(0).getLocation());
    }
  }

  @Test
  public void overlappingVerticesKeepTheirIdentityThroughUndoAndRedo() {
    var left = Location.create(40, 40);
    var right = Location.create(100, 40);
    var bottom = Location.create(70, 100);
    for (boolean closed : new boolean[] {true, false}) {
      var poly = new Poly(closed, List.of(left, right, bottom));
      var model = new Drawing();
      model.addObjects(0, List.of(poly));
      var overlap = new ModelMoveHandleAction(
          model, new HandleGesture(poly.getHandles(null).get(1), -60, 0, 0));

      overlap.doIt();
      assertVertices(poly, left, left, bottom);

      // Move the second vertex again while both handles still share the same coordinates.
      var separationGesture = new HandleGesture(overlap.getNewHandle(), 10, 20, 0);
      var separate = new ModelMoveHandleAction(model, separationGesture);
      var separated = Location.create(50, 60);
      var preview = poly.getHandles(separationGesture);
      assertEquals(left, preview.get(0).getLocation());
      assertEquals(separated, preview.get(1).getLocation());
      separate.doIt();
      assertVertices(poly, left, separated, bottom);

      separate.undo();
      assertVertices(poly, left, left, bottom);
      overlap.undo();
      assertVertices(poly, left, right, bottom);
      overlap.doIt();
      separate.doIt();
      assertVertices(poly, left, separated, bottom);
    }
  }

  @Test
  public void deletingAnOverlappingVertexRemovesTheOneJustDragged() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      var project = new Project(LogisimFile.createNew(new Loader(null), null));
      try {
        var view = new AppearanceView();
        view.setCircuit(project, project.getCircuitState());
        var canvas = view.getCanvas();
        var first = Location.create(40, 40);
        var second = Location.create(100, 40);
        var third = Location.create(100, 100);
        var fourth = Location.create(40, 100);
        var polyline = new Poly(false, List.of(first, second, third, fourth));
        canvas.getModel().addObjects(0, List.of(polyline));
        canvas.getSelection().setSelected(polyline, true);

        drag(canvas, third, first);
        assertVertices(polyline, first, second, first, fourth);
        assertSame(polyline.getHandles(null).get(2), canvas.getSelection().getSelectedHandle());

        click(canvas, first);
        assertSame(polyline.getHandles(null).get(2), canvas.getSelection().getSelectedHandle());

        var separated = Location.create(60, 60);
        drag(canvas, first, separated);
        assertVertices(polyline, first, second, separated, fourth);
        drag(canvas, separated, first);
        assertSame(polyline.getHandles(null).get(2), canvas.getSelection().getSelectedHandle());
        view.getEditHandler().removeControlPoint();
        assertVertices(polyline, first, second, fourth);
        project.undoAction();
        assertVertices(polyline, first, second, first, fourth);
        project.redoAction();
        assertVertices(polyline, first, second, fourth);
      } finally {
        project.getSimulator().shutDown();
      }
    });
  }

  @Test
  public void minimumSizeShapesKeepTheMovedVertexSelectedAfterOverlap() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      var project = new Project(LogisimFile.createNew(new Loader(null), null));
      try {
        var view = new AppearanceView();
        view.setCircuit(project, project.getCircuitState());
        var canvas = (AppearanceCanvas) view.getCanvas();
        var first = Location.create(40, 40);
        var second = Location.create(100, 40);
        var third = Location.create(40, 100);
        var moved = Location.create(60, 60);
        for (boolean closed : new boolean[] {false, true}) {
          var poly = new Poly(closed, closed ? List.of(first, second, third) : List.of(first, second));
          canvas.getModel().addObjects(0, List.of(poly));
          canvas.getSelection().setSelected(poly, true);

          drag(canvas, second, first);
          assertSame(poly.getHandles(null).get(1), canvas.getSelection().getSelectedHandle());
          click(canvas, first);
          assertSame(poly.getHandles(null).get(1), canvas.getSelection().getSelectedHandle());
          var popup = new AppearanceEditPopup(canvas);
          assertFalse(popup.isEnabled(LogisimMenuBar.REMOVE_CONTROL));

          drag(canvas, first, moved);
          if (closed) {
            assertVertices(poly, first, moved, third);
          } else {
            assertVertices(poly, first, moved);
          }
          canvas.getSelection().clearSelected();
          canvas.getModel().removeObjects(List.of(poly));
        }
      } finally {
        project.getSimulator().shutDown();
      }
    });
  }

  @Test
  public void undoingAnOverlappingMovePreservesWhichVertexIsSelected() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      var project = new Project(LogisimFile.createNew(new Loader(null), null));
      try {
        var view = new AppearanceView();
        view.setCircuit(project, project.getCircuitState());
        var canvas = view.getCanvas();
        var first = Location.create(40, 40);
        var second = Location.create(100, 40);
        var third = Location.create(100, 100);
        var fourth = Location.create(40, 100);
        var polyline = new Poly(false, List.of(first, second, third, fourth));
        canvas.getModel().addObjects(0, List.of(polyline));
        canvas.getSelection().setSelected(polyline, true);

        drag(canvas, third, first);
        click(canvas, Location.create(70, 40));
        click(canvas, first);
        assertSame(polyline.getHandles(null).get(0), canvas.getSelection().getSelectedHandle());
        project.undoAction();
        assertVertices(polyline, first, second, third, fourth);
        assertSame(polyline.getHandles(null).get(0), canvas.getSelection().getSelectedHandle());

        click(canvas, third);
        project.redoAction();
        assertVertices(polyline, first, second, first, fourth);
        assertSame(polyline.getHandles(null).get(2), canvas.getSelection().getSelectedHandle());
        project.undoAction();
        assertVertices(polyline, first, second, third, fourth);
        assertSame(polyline.getHandles(null).get(2), canvas.getSelection().getSelectedHandle());
      } finally {
        project.getSimulator().shutDown();
      }
    });
  }

  private static void click(Canvas canvas, Location at) {
    var tool = canvas.getTool();
    tool.mousePressed(canvas, mouse(canvas, MouseEvent.MOUSE_PRESSED, at));
    tool.mouseReleased(canvas, mouse(canvas, MouseEvent.MOUSE_RELEASED, at));
  }

  private static void drag(Canvas canvas, Location from, Location to) {
    var tool = canvas.getTool();
    tool.mousePressed(canvas, mouse(canvas, MouseEvent.MOUSE_PRESSED, from));
    tool.mouseDragged(canvas, mouse(canvas, MouseEvent.MOUSE_DRAGGED, to));
    tool.mouseReleased(canvas, mouse(canvas, MouseEvent.MOUSE_RELEASED, to));
  }

  private static MouseEvent mouse(Canvas canvas, int event, Location at) {
    int button = event == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : MouseEvent.BUTTON1;
    return new MouseEvent(canvas, event, 0, 0, at.getX(), at.getY(), 1, false, button);
  }

  private static void assertVertices(Poly poly, Location... locations) {
    var handles = poly.getHandles(null);
    assertEquals(locations.length, handles.size());
    for (int i = 0; i < locations.length; i++) {
      assertEquals(locations[i], handles.get(i).getLocation());
    }
  }

  @Test
  public void pastedLineIsOffsetFromItsOriginal() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      var project = new Project(LogisimFile.createNew(new Loader(null), null));
      var oldClipboard = Clipboard.get();
      try {
        var view = new AppearanceView();
        view.setCircuit(project, project.getCircuitState());
        var canvas = (AppearanceCanvas) view.getCanvas();
        var model = canvas.getModel();
        var line = new Line(30, 40, 50, 60);
        assertTrue(line.matches(new Line(30, 40, 50, 60)));
        assertFalse(line.matches(new Line(30, 50, 40, 60)));
        model.addObjects(0, List.of(line));
        canvas.getSelection().setSelected(line, true);

        view.getEditHandler().copy();
        view.getEditHandler().paste();

        var lines = model.getObjectsFromBottom().stream().filter(Line.class::isInstance);
        assertTrue(lines.anyMatch(shape -> shape.matches(new Line(40, 50, 60, 70))));
        assertTrue(project.isFileDirty());
      } finally {
        Clipboard.set(oldClipboard);
        project.getSimulator().shutDown();
      }
    });
  }

  @Test
  public void copyingOnlyChangesTheClipboardAndPreservesRedo() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      var project = new Project(LogisimFile.createNew(new Loader(null), null));
      var oldClipboard = Clipboard.get();
      try {
        var view = new AppearanceView();
        view.setCircuit(project, project.getCircuitState());
        var canvas = (AppearanceCanvas) view.getCanvas();
        var model = canvas.getModel();
        var line = new Line(30, 40, 50, 60);
        model.addObjects(0, List.of(line));
        canvas.getSelection().setSelected(line, true);
        project.setFileAsClean();

        view.getEditHandler().copy();
        assertFalse(project.isFileDirty());
        assertFalse(project.getLogisimFile().isDirty());
        assertNull(project.getLastAction());
        assertEquals(1, Clipboard.get().getElements().size());

        view.getEditHandler().paste();
        project.undoAction();
        assertTrue(project.getCanRedo());
        canvas.getSelection().setSelected(line, true);
        view.getEditHandler().copy();
        assertTrue(project.getCanRedo());
        assertFalse(project.isFileDirty());

        view.getEditHandler().cut();
        assertTrue(project.isFileDirty());
        assertFalse(model.getObjectsFromBottom().contains(line));
        project.undoAction();
        assertTrue(model.getObjectsFromBottom().contains(line));
        assertFalse(project.isFileDirty());
      } finally {
        Clipboard.set(oldClipboard);
        project.getSimulator().shutDown();
      }
    });
  }

  @Test
  public void pastedPolyIsOffsetFromItsOriginal() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      var project = new Project(LogisimFile.createNew(new Loader(null), null));
      var oldClipboard = Clipboard.get();
      try {
        var view = new AppearanceView();
        view.setCircuit(project, project.getCircuitState());
        var canvas = (AppearanceCanvas) view.getCanvas();
        var model = canvas.getModel();
        for (boolean closed : new boolean[] {true, false}) {
          var poly = new Poly(closed, List.of(
              Location.create(30, 40), Location.create(60, 40), Location.create(60, 80)));
          var offset = new Poly(closed, List.of(
              Location.create(40, 50), Location.create(70, 50), Location.create(70, 90)));
          assertTrue(poly.matches(new Poly(closed, List.of(
              Location.create(30, 40), Location.create(60, 40), Location.create(60, 80)))));
          model.addObjects(0, List.of(poly));
          canvas.getSelection().setSelected(poly, true);
          view.getEditHandler().copy();
          view.getEditHandler().paste();
          assertTrue(model.getObjectsFromBottom().stream()
              .filter(Poly.class::isInstance)
              .anyMatch(shape -> shape.matches(offset)));
          canvas.getSelection().clearSelected();
          model.removeObjects(List.copyOf(model.getObjectsFromBottom()));
        }
      } finally {
        Clipboard.set(oldClipboard);
        project.getSimulator().shutDown();
      }
    });
  }

  @Test
  public void deletingFirstVertexOfOpenPolylineUndoesBackToHead() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      var project = new Project(LogisimFile.createNew(new Loader(null), null));
      try {
        var view = new AppearanceView();
        view.setCircuit(project, project.getCircuitState());
        var canvas = view.getCanvas();
        var p0 = Location.create(40, 40);
        var p1 = Location.create(100, 40);
        var p2 = Location.create(100, 100);
        var polyline = new Poly(false, List.of(p0, p1, p2));
        canvas.getModel().addObjects(0, List.of(polyline));
        canvas.getSelection().setSelected(polyline, true);

        click(canvas, p0);
        view.getEditHandler().removeControlPoint();
        assertVertices(polyline, p1, p2);
        project.undoAction();
        assertVertices(polyline, p0, p1, p2);
      } finally {
        project.getSimulator().shutDown();
      }
    });
  }
}
