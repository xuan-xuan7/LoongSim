package com.cburch.logisim.gui.main;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.proj.Project;
import org.junit.Test;

public class VirtualBoardScopeTest {
  @Test
  public void virtualBoardModeIsScopedPerProject() {
    Project projA = new Project(LogisimFile.createNew(new Loader(null), null));
    Project projB = new Project(LogisimFile.createNew(new Loader(null), null));
    try {
      assertFalse(Canvas.isVirtualBoardModeActive(projA));
      assertFalse(Canvas.isVirtualBoardModeActive(projB));
      Canvas.enterVirtualBoardMode(projA);
      assertTrue(Canvas.isVirtualBoardModeActive(projA));
      assertFalse(Canvas.isVirtualBoardModeActive(projB));
      Canvas.exitVirtualBoardMode(projA);
      assertFalse(Canvas.isVirtualBoardModeActive(projA));
    } finally {
      projA.getSimulator().shutDown();
      projB.getSimulator().shutDown();
    }
  }
}
