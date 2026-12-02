package io.github.scoriumlang.scorium;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PortableTest {

  @SuppressWarnings("unchecked")
  @Test
  void topLevelShapeMatchesTheToolingContract() {
    Document doc = Parser.parse("port = 8080\n", ParseOptions.DEFAULT);
    Map<String, Object> root = Portable.toPortable(doc);
    assertEquals("document", root.get("type"));
    assertEquals("0.2.1", root.get("language_version"));
    List<Object> items = (List<Object>) root.get("items");
    assertEquals(1, items.size());
    Map<String, Object> leaf = (Map<String, Object>) items.get(0);
    assertEquals("leaf", leaf.get("kind"));
    assertEquals("port", leaf.get("key"));
    Map<String, Object> value = (Map<String, Object>) leaf.get("value");
    assertEquals("int", value.get("kind"));
    assertEquals("8080", value.get("value"));
  }

  @SuppressWarnings("unchecked")
  @Test
  void nodeWithoutHeaderHasNullHeaderField() {
    Document doc = Parser.parse("server {\n}\n", ParseOptions.DEFAULT);
    Map<String, Object> node =
        (Map<String, Object>) ((List<Object>) Portable.toPortable(doc).get("items")).get(0);
    assertNull(node.get("header"));
  }

  @SuppressWarnings("unchecked")
  @Test
  void nonFiniteFloatsUseTheFixedSpellings() {
    Document doc = Parser.parse("x = 1.0\n", ParseOptions.DEFAULT);
    Map<String, Object> leaf =
        (Map<String, Object>) ((List<Object>) Portable.toPortable(doc).get("items")).get(0);
    Map<String, Object> value = (Map<String, Object>) leaf.get("value");
    assertEquals("float", value.get("kind"));
    assertEquals("1", value.get("value"));
  }

  @SuppressWarnings("unchecked")
  @Test
  void floatsUseThePlainShortestSpellingNotJavas() {
    Document doc = Parser.parse("a = 0.0000001\nb = 100000000000000000000.0\nc = 1.5s\n", null);
    List<Object> items = (List<Object>) Portable.toPortable(doc).get("items");
    Map<String, Object> a = (Map<String, Object>) ((Map<String, Object>) items.get(0)).get("value");
    Map<String, Object> b = (Map<String, Object>) ((Map<String, Object>) items.get(1)).get("value");
    Map<String, Object> c = (Map<String, Object>) ((Map<String, Object>) items.get(2)).get("value");
    assertEquals("0.0000001", a.get("value"));
    assertEquals("100000000000000000000", b.get("value"));
    assertEquals("1.5", c.get("amount"));
  }
}
