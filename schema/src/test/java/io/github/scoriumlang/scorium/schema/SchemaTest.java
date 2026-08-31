package io.github.scoriumlang.scorium.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.scoriumlang.scorium.Entry;
import io.github.scoriumlang.scorium.Eval;
import io.github.scoriumlang.scorium.EvalOptions;
import io.github.scoriumlang.scorium.ParseOptions;
import io.github.scoriumlang.scorium.Parser;
import io.github.scoriumlang.scorium.Value;
import java.util.List;
import org.junit.jupiter.api.Test;

class SchemaTest {

  private static List<Entry> eval(String src) {
    return Eval.evaluate(Parser.parse(src, ParseOptions.DEFAULT), EvalOptions.DEFAULT);
  }

  @Test
  void matchingDocumentIsValid() {
    Schema schema =
        Schema.builder()
            .node(
                "server",
                NodeSchema.builder()
                    .requiredKey("host", BuiltinType.STRING)
                    .requiredKey("port", BuiltinType.INTEGER)
                    .build())
            .build();
    ValidationResult result =
        schema.validate(eval("server {\n    host = localhost\n    port = 8080\n}\n"));
    assertTrue(result.isValid(), () -> result.errors().toString());
  }

  @Test
  void unknownNodeIsRejectedWithSuggestion() {
    Schema schema = Schema.builder().node("server", NodeSchema.builder().build()).build();
    ValidationResult result = schema.validate(eval("sevrer {\n}\n"));
    assertEquals(1, result.errors().size());
    SchemaException e = result.errors().get(0);
    assertEquals("scorium::schema::unknown_node", e.code());
    assertEquals("server", e.suggestion());
  }

  @Test
  void unknownKeyIsRejectedWithSuggestion() {
    Schema schema =
        Schema.builder()
            .node("server", NodeSchema.builder().key("port", BuiltinType.INTEGER).build())
            .build();
    ValidationResult result = schema.validate(eval("server {\n    prit = 8080\n}\n"));
    SchemaException e = result.errors().get(0);
    assertEquals("scorium::schema::unknown_key", e.code());
    assertEquals("server", e.node());
    assertEquals("prit", e.key());
    assertEquals("port", e.suggestion());
  }

  @Test
  void wrongTypeIsRejected() {
    Schema schema =
        Schema.builder()
            .node("server", NodeSchema.builder().key("port", BuiltinType.INTEGER).build())
            .build();
    ValidationResult result = schema.validate(eval("server {\n    port = nope\n}\n"));
    assertEquals("scorium::schema::wrong_type", result.errors().get(0).code());
  }

  @Test
  void floatKeyAcceptsAnIntValueByImplicitWidening() {
    Schema schema =
        Schema.builder()
            .node("server", NodeSchema.builder().key("ratio", BuiltinType.FLOAT).build())
            .build();
    ValidationResult result = schema.validate(eval("server {\n    ratio = 1\n}\n"));
    assertTrue(result.isValid());
  }

  @Test
  void duplicateKeyIsRejectedByDefault() {
    Schema schema =
        Schema.builder()
            .node("server", NodeSchema.builder().key("port", BuiltinType.INTEGER).build())
            .build();
    ValidationResult result =
        schema.validate(eval("server {\n    port = 8080\n    port = 9090\n}\n"));
    assertEquals("scorium::schema::duplicate_key", result.errors().get(0).code());
  }

  @Test
  void duplicateKeyPolicyLastWinsSuppressesTheError() {
    Schema schema =
        Schema.builder()
            .node(
                "server",
                NodeSchema.builder()
                    .key("port", BuiltinType.INTEGER)
                    .duplicateKeyPolicy(DuplicateKeyPolicy.LAST_WINS)
                    .build())
            .build();
    ValidationResult result =
        schema.validate(eval("server {\n    port = 8080\n    port = 9090\n}\n"));
    assertTrue(result.isValid());
  }

  @Test
  void missingRequiredKeysAreReportedInSortedOrder() {
    Schema schema =
        Schema.builder()
            .node(
                "server",
                NodeSchema.builder()
                    .requiredKey("port", BuiltinType.INTEGER)
                    .requiredKey("host", BuiltinType.STRING)
                    .build())
            .build();
    ValidationResult result = schema.validate(eval("server {\n}\n"));
    assertEquals(2, result.errors().size());
    assertEquals("host", result.errors().get(0).key());
    assertEquals("port", result.errors().get(1).key());
  }

  @Test
  void headerValidatorRejectsADisallowedHeader() {
    Schema schema =
        Schema.builder()
            .node(
                "server",
                NodeSchema.builder()
                    .header(
                        header ->
                            "primary".equals(header)
                                ? HeaderValidator.Result.OK
                                : HeaderValidator.Result.reject())
                    .build())
            .build();
    ValidationResult result = schema.validate(eval("server secondary {\n}\n"));
    assertEquals("scorium::schema::invalid_header", result.errors().get(0).code());
    assertEquals("server", result.errors().get(0).node());
  }

  @Test
  void listTypeValidatesEveryElement() {
    Schema schema =
        Schema.builder()
            .node(
                "theme",
                NodeSchema.builder().requiredKey("colors", ListType.of(BuiltinType.COLOR)).build())
            .build();
    ValidationResult ok = schema.validate(eval("theme {\n    colors = [#112233, #445566]\n}\n"));
    assertTrue(ok.isValid());
    ValidationResult bad = schema.validate(eval("theme {\n    colors = [#112233, true]\n}\n"));
    assertFalse(bad.isValid());
  }

  @Test
  void customTypeRunsHostDefinedValidation() {
    ValueType port =
        CustomType.of(
            "port number",
            value ->
                (value instanceof Value.IntValue(long n) && n > 0 && n < 65536)
                    ? CustomType.Result.OK
                    : CustomType.Result.reject("must be between 1 and 65535"));
    Schema schema =
        Schema.builder()
            .node("server", NodeSchema.builder().requiredKey("port", port).build())
            .build();
    assertTrue(schema.validate(eval("server {\n    port = 8080\n}\n")).isValid());
    ValidationResult bad = schema.validate(eval("server {\n    port = 99999\n}\n"));
    assertTrue(bad.errors().get(0).getMessage().contains("must be between 1 and 65535"));
  }

  @Test
  void allowUnknownKeysSuppressesTheUnknownKeyError() {
    Schema schema =
        Schema.builder().node("theme", NodeSchema.builder().allowUnknownKeys(true).build()).build();
    assertTrue(schema.validate(eval("theme {\n    extra = allowed\n}\n")).isValid());
  }

  @Test
  void allowUnknownNodesSuppressesTheUnknownNodeErrorAtTheRoot() {
    Schema schema = Schema.builder().allowUnknownNodes(true).build();
    assertTrue(schema.validate(eval("anything {\n}\n")).isValid());
  }

  @Test
  void rootLevelDuplicateKeysAlwaysError() {
    // Unlike a node body, the document root has no configurable duplicate-key policy.
    Schema schema = Schema.builder().key("port", BuiltinType.INTEGER).build();
    ValidationResult result = schema.validate(eval("port = 8080\nport = 9090\n"));
    assertEquals("scorium::schema::duplicate_key", result.errors().get(0).code());
  }
}
