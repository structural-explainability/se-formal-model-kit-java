package io.github.structuralexplainability.formalmodelkit.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class CoreTest {

    @Test
    void jsonEscapesAndKeepsOrder() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("b", "quote \" slash \\ newline \n tab \t ctrl \u0001");
        m.put("a", Arrays.asList(1, 2L, true, null));
        m.put("empty", List.of());
        String expected = """
            {
              "b": "quote \\" slash \\\\ newline \\n tab \\t ctrl \\u0001",
              "a": [
                1,
                2,
                true,
                null
              ],
              "empty": []
            }
            """;
        assertEquals(expected, Json.write(m));
    }

    @Test
    void jsonRejectsUnsupportedValues() {
        assertThrows(IllegalArgumentException.class, () -> Json.write(new Object()));
        assertThrows(IllegalArgumentException.class, () -> Json.write(Double.NaN));
    }

    @Test
    void tableAlignsColumnsAndTrimsLines() {
        String out = new Table("a", "long heading", "c").row("xyz", "1", "").render("  ");
        assertEquals("  a    long heading  c\n  xyz  1\n", out);
    }

    @Test
    void tableRejectsWrongCellCount() {
        assertThrows(IllegalArgumentException.class, () -> new Table("a", "b").row("only one"));
    }
}
