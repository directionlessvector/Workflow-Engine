package dev.dwe.sdk.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class JsonValuesTest {

    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private static boolean eq(JsonNode a, JsonNode b) {
        return JsonValues.equalByValue(a, b) && JsonValues.equalByValue(b, a);
    }

    @Test
    void sameNumberWithADifferentNodeTypeIsEqual() {
        assertTrue(eq(F.numberNode(5L), F.numberNode(5)));
        assertTrue(eq(F.numberNode(0.1f), F.numberNode(0.1d)));
        assertTrue(eq(F.numberNode(new BigDecimal("1.10")), F.numberNode(1.1d)));
        assertTrue(eq(F.numberNode(new BigDecimal("4")), F.numberNode(4)));
        assertTrue(eq(F.numberNode(4.0d), F.numberNode(4)));
        assertTrue(eq(F.numberNode(5_000_000_000L), F.numberNode(new java.math.BigInteger("5000000000"))));
    }

    @Test
    void differentNumbersAreNotEqual() {
        assertFalse(eq(F.numberNode(5L), F.numberNode(6)));
        assertFalse(eq(F.numberNode(0.1d), F.numberNode(0.2d)));
        assertFalse(eq(F.numberNode(0.1f), F.numberNode(0.2d)));
        assertFalse(eq(F.numberNode(4.5d), F.numberNode(4)));
        assertFalse(eq(F.numberNode(5_000_000_001L), F.numberNode(5_000_000_000L)));
    }

    @Test
    void nestingIsComparedByValueToo() {
        var a = F.objectNode().put("n", 5L);
        a.putArray("xs").add(1.0f).add(2L);
        var b = F.objectNode().put("n", 5);
        b.putArray("xs").add(1.0d).add(2);
        assertTrue(eq(a, b));
        b.putArray("xs").add(1.0d).add(3);
        assertFalse(eq(a, b));
    }

    @Test
    void otherTypesStillCompareStrictly() {
        assertTrue(eq(F.textNode("a"), F.textNode("a")));
        assertFalse(eq(F.textNode("5"), F.numberNode(5)));
        assertFalse(eq(F.booleanNode(true), F.booleanNode(false)));
        assertTrue(eq(null, F.nullNode()));
        assertFalse(eq(F.nullNode(), F.numberNode(0)));
        assertFalse(eq(F.objectNode().put("a", 1), F.objectNode().put("b", 1)));
        assertFalse(eq(F.arrayNode().add(1), F.arrayNode().add(1).add(2)));
    }
}
