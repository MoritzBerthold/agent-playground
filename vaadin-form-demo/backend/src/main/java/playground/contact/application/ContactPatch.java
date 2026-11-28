package playground.contact.application;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

public final class ContactPatch {
    private ContactPatch() {}

    public static ArrayNode diff(JsonNode from, JsonNode to) {
        var patch = JsonNodeFactory.instance.arrayNode();
        diff(patch, "", from, to);
        return patch;
    }

    private static void diff(ArrayNode patch, String path, JsonNode from, JsonNode to) {
        if (from.equals(to)) return;
        if (from instanceof ObjectNode oldObject && to instanceof ObjectNode newObject) {
            oldObject.properties().forEach(field -> {
                if (!newObject.has(field.getKey())) operation(patch, "remove", child(path, field.getKey()));
            });
            newObject.properties().forEach(field -> {
                String key = field.getKey();
                if (oldObject.has(key)) diff(patch, child(path, key), oldObject.get(key), field.getValue());
                else operation(patch, "add", child(path, key)).set("value", field.getValue());
            });
        } else if (from instanceof ArrayNode oldArray && to instanceof ArrayNode newArray) {
            var working = oldArray.deepCopy();
            for (int index = 0; index < newArray.size(); index++) {
                JsonNode value = newArray.get(index);
                String position = path + "/" + index;
                if (index < working.size() && value.equals(working.get(index))) continue;
                if (working.size() == newArray.size()) {
                    int destination = find(newArray, working.get(index), index + 2);
                    if (destination >= 0) {
                        var moved = working.deepCopy();
                        moved.insert(destination, moved.remove(index));
                        if (moved.equals(newArray)) {
                            operation(patch, "move", path + "/" + destination).put("from", position);
                            return;
                        }
                    }
                }
                int match = find(working, value, index + 1);
                while (match >= 0 && find(newArray, working.get(index), index + 1) < 0) {
                    operation(patch, "remove", position);
                    working.remove(index);
                    if (--match == index) break;
                }
                if (match == index) continue;
                if (match >= 0) {
                    operation(patch, "move", position).put("from", path + "/" + match);
                    working.insert(index, working.remove(match));
                } else if (index == working.size() || find(newArray, working.get(index), index + 1) >= 0) {
                    operation(patch, "add", position).set("value", value);
                    working.insert(index, value);
                } else {
                    diff(patch, position, working.get(index), value);
                    working.set(index, value);
                }
            }
            while (working.size() > newArray.size()) {
                int index = working.size() - 1;
                operation(patch, "remove", path + "/" + index);
                working.remove(index);
            }
        } else {
            operation(patch, "replace", path).set("value", to);
        }
    }

    private static int find(ArrayNode values, JsonNode value, int start) {
        for (int index = start; index < values.size(); index++) {
            if (values.get(index).equals(value)) return index;
        }
        return -1;
    }

    private static String child(String path, String key) {
        return path + "/" + key.replace("~", "~0").replace("/", "~1");
    }

    private static ObjectNode operation(ArrayNode patch, String op, String path) {
        return patch.addObject().put("op", op).put("path", path);
    }

    public static ObjectNode apply(ObjectNode base, JsonNode patch) {
        ObjectNode result = base.deepCopy();
        if (patch.isObject()) {
            mergeLegacy(result, patch);
            return result;
        }
        if (!patch.isArray()) throw invalid();
        for (JsonNode operation : patch) {
            String path = text(operation, "path");
            switch (text(operation, "op")) {
                case "add" -> edit(result, path, value(operation), true);
                case "remove" -> edit(result, path, null, false);
                case "replace" -> edit(result, path, value(operation), false);
                case "move" -> edit(result, path, edit(result, text(operation, "from"), null, false), true);
                default -> throw invalid();
            }
        }
        return result;
    }

    public static ObjectNode applyMerge(ObjectNode base, JsonNode patch) {
        if (!patch.isObject()) throw new IllegalArgumentException("A contact merge patch must be an object");
        return mergeObject(base, patch);
    }

    private static ObjectNode mergeObject(JsonNode base, JsonNode patch) {
        ObjectNode result = base instanceof ObjectNode object ? object.deepCopy() : JsonNodeFactory.instance.objectNode();
        patch.properties().forEach(field -> {
            String key = field.getKey();
            JsonNode value = field.getValue();
            if (value.isNull()) result.remove(key);
            else if (value.isObject()) result.set(key, mergeObject(result.get(key), value));
            else result.set(key, value.deepCopy());
        });
        return result;
    }

    public static ObjectNode applyDraft(ObjectNode base, JsonNode draft) {
        return wrappedDraft(draft) ? apply(apply(base, draft.get("legacy")), draft.get("operations"))
                : apply(base, draft);
    }

    public static boolean wrappedDraft(JsonNode draft) {
        return draft.path("legacy").isObject() && draft.path("operations").isArray();
    }

    private static void mergeLegacy(ObjectNode target, JsonNode patch) {
        patch.properties().forEach(field -> {
            if (target.get(field.getKey()) instanceof ObjectNode child && field.getValue().isObject()) {
                mergeLegacy(child, field.getValue());
            } else target.set(field.getKey(), field.getValue().deepCopy());
        });
    }

    private static String text(JsonNode node, String key) {
        if (!node.path(key).isString()) throw invalid();
        return node.get(key).asString();
    }

    private static JsonNode value(JsonNode node) {
        if (!node.has("value")) throw invalid();
        return node.get("value").deepCopy();
    }

    private static JsonNode edit(ObjectNode root, String path, JsonNode value, boolean add) {
        if (!path.startsWith("/") || path.matches(".*~(?![01]).*")) throw invalid();
        int separator = path.lastIndexOf('/');
        JsonNode parent = root.at(path.substring(0, separator));
        String key = path.substring(separator + 1).replace("~1", "/").replace("~0", "~");
        if (parent instanceof ObjectNode object) {
            if (!add && !object.has(key)) throw invalid();
            return value == null ? object.remove(key) : object.replace(key, value);
        }
        if (parent instanceof ArrayNode array) {
            if (add && "-".equals(key)) {
                array.add(value);
                return null;
            }
            if (!key.matches("0|[1-9][0-9]{0,8}")) throw invalid();
            int index = Integer.parseInt(key);
            if (add && index <= array.size()) {
                array.insert(index, value);
                return null;
            }
            if (index >= array.size()) throw invalid();
            return value == null ? array.remove(index) : array.set(index, value);
        }
        throw invalid();
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid contact patch operation");
    }
}
