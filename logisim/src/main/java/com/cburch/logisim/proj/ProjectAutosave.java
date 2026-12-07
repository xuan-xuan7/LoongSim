package com.cburch.logisim.proj;

import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import javax.swing.Timer;

/** Periodic non-destructive autosave manager for open Logisim projects. */
public final class ProjectAutosave {
  private static final int AUTOSAVE_INTERVAL_MS = 60_000;
  private final Timer timer;

  public ProjectAutosave(Project proj) {
    this.timer = new Timer(AUTOSAVE_INTERVAL_MS, e -> writeAutosave(proj));
    this.timer.setRepeats(true);
  }

  public void start() {
    if (!timer.isRunning()) {
      timer.start();
    }
  }

  public void stop() {
    if (timer.isRunning()) {
      timer.stop();
    }
  }

  public static File getAutosaveFile(File mainFile) {
    if (mainFile == null) return null;
    File abs = mainFile.getAbsoluteFile();
    File parent = abs.getParentFile();
    if (parent == null) return null;
    return new File(parent, "." + abs.getName() + ".autosave.circ");
  }

  public static boolean writeAutosave(Project proj) {
    if (proj == null || !proj.isFileDirty()) return false;
    LogisimFile logisimFile = proj.getLogisimFile();
    if (logisimFile == null) return false;
    Loader loader = logisimFile.getLoader();
    if (loader == null) return false;
    File mainFile = loader.getMainFile();
    File autosaveFile = getAutosaveFile(mainFile);
    if (autosaveFile == null) return false;

    File tmpFile = new File(autosaveFile.getParentFile(), autosaveFile.getName() + ".tmp");
    try {
      if (!loader.saveAutosave(logisimFile, mainFile, tmpFile)) {
        if (tmpFile.exists()) {
          tmpFile.delete();
        }
        return false;
      }
      Files.move(
          tmpFile.toPath(),
          autosaveFile.toPath(),
          StandardCopyOption.REPLACE_EXISTING);
      return true;
    } catch (IOException ex) {
      if (tmpFile.exists()) {
        tmpFile.delete();
      }
      return false;
    }
  }

  public static void deleteAutosave(File mainFile) {
    File autosaveFile = getAutosaveFile(mainFile);
    if (autosaveFile != null && autosaveFile.exists()) {
      autosaveFile.delete();
    }
  }

  public static boolean hasNewerAutosave(File mainFile) {
    if (mainFile == null || !mainFile.exists()) return false;
    File autosaveFile = getAutosaveFile(mainFile);
    return autosaveFile != null
        && autosaveFile.isFile()
        && autosaveFile.length() > 0
        && autosaveFile.lastModified() > mainFile.lastModified();
  }
}
