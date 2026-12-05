package com.cburch.logisim.file;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ModernCircCompatibilityTest {
  @Test
  public void opens5xCircWithUnknownTagMissingComponentAndBadAttrValue() throws Exception {
    String xml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n"
            + "<project source=\"5.0.0\" version=\"1.0\">\n"
            + "  <lib desc=\"#Wiring\" name=\"0\"/>\n"
            + "  <lib desc=\"#Gates\" name=\"1\"/>\n"
            + "  <future_metadata foo=\"bar\"/>\n"
            + "  <main name=\"main\"/>\n"
            + "  <circuit name=\"main\">\n"
            + "    <comp lib=\"0\" loc=\"(100,100)\" name=\"Pin\">\n"
            + "      <a name=\"type\" val=\"output\"/>\n"
            + "      <a name=\"appearance\" val=\"FutureThemePinStyle\"/>\n"
            + "    </comp>\n"
            + "    <comp lib=\"0\" loc=\"(200,100)\" name=\"NonExistent5xChip\"/>\n"
            + "    <wire from=\"(100,100)\" to=\"(160,100)\"/>\n"
            + "  </circuit>\n"
            + "</project>\n";

    List<String> errors = new ArrayList<>();
    Loader loader =
        new Loader(null) {
          @Override
          public void showError(String description) {
            errors.add(description);
          }
        };

    File tmpFile = Files.createTempFile("compat5x-", ".circ").toFile();
    tmpFile.deleteOnExit();
    Files.write(tmpFile.toPath(), xml.getBytes(StandardCharsets.UTF_8));

    LogisimFile file = loader.openLogisimFile(tmpFile);

    assertNotNull(file);
    assertEquals(1, file.getCircuitCount());
    assertEquals(1, file.getMainCircuit().getNonWires().size());
    assertEquals(1, file.getMainCircuit().getWires().size());
    assertEquals(1, errors.size());
    String summary = errors.get(0);
    assertTrue(summary.contains("5.0.0"));
    assertTrue(summary.contains("future_metadata"));
    assertTrue(summary.contains("FutureThemePinStyle"));
    assertTrue(summary.contains("NonExistent5xChip"));
  }
}
