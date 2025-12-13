package server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class JsonHelpers {

	public static ObjectMapper mapper = new ObjectMapper();

	public static String getString (JsonNode node, String field) {
		return getString(node, field, null);
	}
	public static String getString(JsonNode node, String field, String defaultValue) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return defaultValue;
        String value = child.asText();
        return value.isBlank() ? defaultValue : value;
    }

	public static int getInt (JsonNode node, String field) {
		return getInt(node, field, 0);
	}
    public static int getInt(JsonNode node, String field, int defaultValue) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return defaultValue;
        return child.asInt(defaultValue);
    }

	public static boolean getBoolean (JsonNode node, String field) {
		return getBoolean(node, field, false);
	}
	public static boolean getBoolean(JsonNode node, String field, boolean defaultValue) {
		JsonNode child = node.get(field);
		if (child == null || child.isNull()) return defaultValue;
		return child.asBoolean(defaultValue);
	}
}
