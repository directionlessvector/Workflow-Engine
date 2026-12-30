package dev.dwe.sdk.internal;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Iterator;
import java.util.Map;

/**
 * Compares payloads by value. A number's node type is not part of its value: a long is a LongNode
 * when the code produces it and an IntNode after history went through jsonb and back, a float a
 * FloatNode then a DoubleNode, a BigDecimal a DecimalNode then a DoubleNode. {@code JsonNode.equals}
 * says those differ, which would report a correct workflow as non-deterministic after a restart.
 *
 * <p>Integers compare exactly. If either side is fractional both are compared as doubles (a float
 * by its shortest decimal form, which is what its JSON text says), so differences below double
 * precision are invisible. That is the precision the wire format keeps anyway.
 */
final class JsonValues {

    private JsonValues() {}

    static boolean equalByValue(JsonNode a, JsonNode b) {
        if (a == null || a.isNull()) {
            return b == null || b.isNull();
        }
        if (b == null || b.isNull()) {
            return false;
        }
        if (a.isNumber() && b.isNumber()) {
            return numbersEqual(a, b);
        }
        if (a.isObject() && b.isObject()) {
            if (a.size() != b.size()) {
                return false;
            }
            for (Iterator<Map.Entry<String, JsonNode>> it = a.fields(); it.hasNext(); ) {
                var field = it.next();
                if (!b.has(field.getKey()) || !equalByValue(field.getValue(), b.get(field.getKey()))) {
                    return false;
                }
            }
            return true;
        }
        if (a.isArray() && b.isArray()) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!equalByValue(a.get(i), b.get(i))) {
                    return false;
                }
            }
            return true;
        }
        return a.equals(b); // text, boolean, and type mismatches
    }

    private static boolean numbersEqual(JsonNode a, JsonNode b) {
        if (a.isIntegralNumber() && b.isIntegralNumber()) {
            return a.bigIntegerValue().equals(b.bigIntegerValue());
        }
        return asDouble(a) == asDouble(b);
    }

    private static double asDouble(JsonNode n) {
        if (n.isIntegralNumber()) {
            return n.bigIntegerValue().doubleValue();
        }
        if (n.isFloat()) {
            return Double.parseDouble(Float.toString(n.floatValue()));
        }
        return n.doubleValue();
    }

}
