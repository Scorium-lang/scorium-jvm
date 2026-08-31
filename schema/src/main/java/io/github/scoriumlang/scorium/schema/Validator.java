package io.github.scoriumlang.scorium.schema;

import io.github.scoriumlang.scorium.Entry;
import io.github.scoriumlang.scorium.SourceSpan;
import io.github.scoriumlang.scorium.Value;
import io.github.scoriumlang.scorium.Values;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Ported from scorium-go's {@code schema.Validate}/{@code validateNode}/{@code checkType}. */
final class Validator {

  private Validator() {}

  static ValidationResult validate(Schema schema, List<Entry> entries, ValidateOptions options) {
    List<SchemaException> errors = new ArrayList<>();
    Set<String> rootSeen = new HashSet<>();
    Set<String> requiredSeen = new HashSet<>();

    for (Entry entry : entries) {
      if (entry instanceof Entry.NodeEntry node) {
        NodeSchema nodeSchema = schema.nodes().get(node.name());
        if (nodeSchema != null) {
          validateNode(node, nodeSchema, options, errors);
        } else if (!schema.allowUnknownNodes()) {
          errors.add(
              schemaErr(
                  "scorium::schema::unknown_node",
                  "unknown node `" + node.name() + "`",
                  node.span(),
                  options,
                  null,
                  null,
                  Suggest.nearest(node.name(), schema.nodes().keySet())));
        }
      } else if (entry instanceof Entry.LeafEntry leaf) {
        // The document root always uses ERROR policy for duplicates -- unlike a node body, Schema
        // has no per-root duplicate-key policy field, matching scorium-go exactly.
        addDuplicateError(leaf, rootSeen, errors, options, DuplicateKeyPolicy.ERROR);
        requiredSeen.add(leaf.key());
        KeySchema keySchema = schema.rootKeys().get(leaf.key());
        if (keySchema == null) {
          errors.add(
              schemaErr(
                  "scorium::schema::unknown_key",
                  "unknown key `" + leaf.key() + "`",
                  leaf.span(),
                  options,
                  "<document>",
                  leaf.key(),
                  Suggest.nearest(leaf.key(), schema.rootKeys().keySet())));
        } else {
          String msg = checkType(keySchema.valueType(), leaf.value());
          if (msg != null) {
            errors.add(
                schemaErr(
                    "scorium::schema::wrong_type",
                    "wrong type for `" + leaf.key() + "`: " + msg,
                    leaf.span(),
                    options,
                    null,
                    leaf.key(),
                    null));
          }
        }
      }
      // IncludeEntry/HostCallEntry: not part of schema validation.
    }

    SourceSpan documentSpan = entries.isEmpty() ? new SourceSpan(0, 1) : entrySpan(entries.get(0));
    addMissingRequired(
        schema.rootKeys(), requiredSeen, "<document>", documentSpan, options, errors);
    return new ValidationResult(List.copyOf(errors));
  }

  private static void validateNode(
      Entry.NodeEntry node,
      NodeSchema schema,
      ValidateOptions options,
      List<SchemaException> errors) {
    if (schema.headerValidator() != null) {
      HeaderValidator.Result result = schema.headerValidator().validate(node.header());
      if (!result.ok()) {
        String msg = result.message() != null ? result.message() : "header was rejected";
        errors.add(
            schemaErr(
                "scorium::schema::invalid_header",
                "invalid header for node `" + node.name() + "`: " + msg,
                node.span(),
                options,
                node.name(),
                null,
                null));
      }
    }

    Set<String> seen = new HashSet<>();
    Set<String> requiredSeen = new HashSet<>();
    for (Entry child : node.children()) {
      if (child instanceof Entry.LeafEntry leaf) {
        addDuplicateError(leaf, seen, errors, options, schema.duplicateKeyPolicy());
        requiredSeen.add(leaf.key());
        KeySchema keySchema = schema.keys().get(leaf.key());
        if (keySchema != null) {
          String msg = checkType(keySchema.valueType(), leaf.value());
          if (msg != null) {
            errors.add(
                schemaErr(
                    "scorium::schema::wrong_type",
                    "wrong type for `" + leaf.key() + "`: " + msg,
                    leaf.span(),
                    options,
                    null,
                    leaf.key(),
                    null));
          }
        } else if (!schema.allowUnknownKeys()) {
          errors.add(
              schemaErr(
                  "scorium::schema::unknown_key",
                  "unknown key `" + leaf.key() + "`",
                  leaf.span(),
                  options,
                  node.name(),
                  leaf.key(),
                  Suggest.nearest(leaf.key(), schema.keys().keySet())));
        }
      } else if (child instanceof Entry.NodeEntry childNode) {
        NodeSchema childSchema = schema.children().get(childNode.name());
        if (childSchema != null) {
          validateNode(childNode, childSchema, options, errors);
        } else {
          errors.add(
              schemaErr(
                  "scorium::schema::unknown_node",
                  "unknown node `" + childNode.name() + "`",
                  childNode.span(),
                  options,
                  null,
                  null,
                  Suggest.nearest(childNode.name(), schema.children().keySet())));
        }
      }
    }
    addMissingRequired(schema.keys(), requiredSeen, node.name(), node.span(), options, errors);
  }

  private static String checkType(ValueType expected, Value value) {
    return switch (expected) {
      case BuiltinType t -> {
        if (t == BuiltinType.ANY) {
          yield null;
        }
        if (t == BuiltinType.FLOAT
            && (value instanceof Value.FloatValue || value instanceof Value.IntValue)) {
          yield null;
        }
        if (Values.typeName(value).equals(t.valueKindName())) {
          yield null;
        }
        yield "expected " + t.text() + ", found " + Values.typeName(value);
      }
      case ListType(ValueType items) -> {
        if (!(value instanceof Value.ListValue(List<Value> list))) {
          yield "expected " + ValueType.typeName(expected) + ", found " + Values.typeName(value);
        }
        String message = null;
        for (Value item : list) {
          message = checkType(items, item);
          if (message != null) {
            break;
          }
        }
        yield message;
      }
      case CustomType(String name, CustomType.Validator validate) -> {
        CustomType.Result result = validate.check(value);
        yield result.ok()
            ? null
            : (result.message() != null
                ? result.message()
                : "expected " + name + ", found " + Values.typeName(value));
      }
    };
  }

  private static void addDuplicateError(
      Entry.LeafEntry entry,
      Set<String> seen,
      List<SchemaException> errors,
      ValidateOptions options,
      DuplicateKeyPolicy policy) {
    if (seen.contains(entry.key())) {
      if (policy == DuplicateKeyPolicy.ERROR) {
        errors.add(
            schemaErr(
                "scorium::schema::duplicate_key",
                "duplicate key `" + entry.key() + "`",
                entry.span(),
                options,
                null,
                entry.key(),
                null));
      }
      return;
    }
    seen.add(entry.key());
  }

  /**
   * Sorted for deterministic output -- {@code Map} iteration order isn't guaranteed to be, and
   * every port must agree on error order.
   */
  private static void addMissingRequired(
      Map<String, KeySchema> keys,
      Set<String> seen,
      String node,
      SourceSpan span,
      ValidateOptions options,
      List<SchemaException> errors) {
    for (String key : keys.keySet().stream().sorted().toList()) {
      if (keys.get(key).required() && !seen.contains(key)) {
        errors.add(
            schemaErr(
                "scorium::schema::missing_required_key",
                "missing required key `" + key + "` in `" + node + "`",
                span,
                options,
                node,
                key,
                null));
      }
    }
  }

  private static SchemaException schemaErr(
      String code,
      String message,
      SourceSpan span,
      ValidateOptions options,
      String node,
      String key,
      String suggestion) {
    return new SchemaException(code, message, options.source(), span, node, key, suggestion);
  }

  private static SourceSpan entrySpan(Entry e) {
    return switch (e) {
      case Entry.LeafEntry(var ignoredKey, var ignoredValue, SourceSpan span) -> span;
      case Entry.NodeEntry(
              var ignoredName,
              var ignoredHeader,
              var ignoredChildren,
              SourceSpan span) ->
          span;
      case Entry.IncludeEntry(var ignoredPath, SourceSpan span) -> span;
      case Entry.HostCallEntry(
              var ignoredName,
              var ignoredArgs,
              var ignoredResult,
              SourceSpan span) ->
          span;
    };
  }
}
