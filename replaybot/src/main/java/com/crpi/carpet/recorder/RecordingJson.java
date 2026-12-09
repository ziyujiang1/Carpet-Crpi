package com.crpi.carpet.recorder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Legacy JSON serialization, kept only to read recordings saved by earlier
 * versions. New recordings are written as compressed NBT (.rec).
 */
final class RecordingJson {
    private RecordingJson() {
    }

    public static String toJson(Recording recording) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"name\":").append(quote(recording.name))
            .append(",\"author\":").append(quote(recording.author))
            .append(",\"created\":").append(recording.created)
            .append(",\"mode\":").append(quote(recording.gameMode))
            .append(",\"frames\":[");
        for (int i = 0; i < recording.frames.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(frameJson(recording.frames.get(i)));
        }
        return sb.append("]}").toString();
    }

    private static String frameJson(RecordingFrame f) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"x\":").append(num(f.x()))
            .append(",\"y\":").append(num(f.y()))
            .append(",\"z\":").append(num(f.z()))
            .append(",\"yaw\":").append(num(f.yaw()))
            .append(",\"pitch\":").append(num(f.pitch()))
            .append(",\"sn\":").append(f.sneak() ? 1 : 0)
            .append(",\"sp\":").append(f.sprint() ? 1 : 0)
            .append(",\"s\":").append(f.slot())
            .append(",\"a\":[");
        List<ActionEvent> actions = f.actions();
        for (int i = 0; i < actions.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            ActionEvent a = actions.get(i);
            sb.append("{\"t\":\"").append(a.type().name().toLowerCase(Locale.ROOT)).append("\"");
            if (a.pos() != null) {
                sb.append(",\"x\":").append(a.pos().getX())
                    .append(",\"y\":").append(a.pos().getY())
                    .append(",\"z\":").append(a.pos().getZ());
            }
            if (a.dir() != null) {
                sb.append(",\"d\":\"").append(a.dir().name().toLowerCase(Locale.ROOT)).append("\"");
            }
            if (a.type() == ActionType.ATTACK || a.type() == ActionType.INTERACT_ENTITY) {
                sb.append(",\"ex\":").append(num(a.entityX()))
                    .append(",\"ey\":").append(num(a.entityY()))
                    .append(",\"ez\":").append(num(a.entityZ()));
            }
            if (a.type() == ActionType.GUI_CLICK) {
                sb.append(",\"s\":").append(a.slot())
                    .append(",\"b\":").append(a.button());
                if (a.actionType() != null) {
                    sb.append(",\"at\":\"").append(a.actionType().name()).append("\"");
                }
            }
            sb.append("}");
        }
        return sb.append("]}").toString();
    }

    public static Recording fromJson(String json) {
        JsonNode root = JsonNode.parse(json);
        if (root == null) {
            return null;
        }
        String name = root.str("name", "recording");
        String author = root.str("author", "unknown");
        long created = root.lng("created", 0);
        String mode = root.str("mode", "survival");
        List<RecordingFrame> frames = new ArrayList<>();
        List<JsonNode> frameNodes = root.list("frames");
        if (frameNodes != null) {
            for (JsonNode fn : frameNodes) {
                List<ActionEvent> actions = new ArrayList<>();
                List<JsonNode> actionNodes = fn.list("a");
                if (actionNodes != null) {
                    for (JsonNode an : actionNodes) {
                        String t = an.str("t", "");
                        ActionType type = switch (t) {
                            case "dig" -> ActionType.DIG;
                            case "use" -> ActionType.USE;
                            case "use_item" -> ActionType.USE_ITEM;
                            case "attack" -> ActionType.ATTACK;
                            case "gui" -> ActionType.GUI_CLICK;
                            case "use_release" -> ActionType.USE_RELEASE;
                            case "close_gui" -> ActionType.CLOSE_GUI;
                            default -> null;
                        };
                        if (type == null) {
                            continue;
                        }
                        if (type == ActionType.ATTACK) {
                            actions.add(ActionEvent.entityAction(an.dbl("ex", 0), an.dbl("ey", 0), an.dbl("ez", 0)));
                        } else if (type == ActionType.GUI_CLICK) {
                            ClickType slotAction = null;
                            String at = an.str("at", "");
                            try {
                                slotAction = ClickType.valueOf(at);
                            } catch (IllegalArgumentException ignored) {
                            }
                            actions.add(ActionEvent.guiAction(an.intg("s", 0), an.intg("b", 0), slotAction));
                        } else if (type == ActionType.USE_RELEASE || type == ActionType.CLOSE_GUI) {
                            actions.add(ActionEvent.simpleAction(type));
                        } else {
                            BlockPos pos = new BlockPos(an.intg("x", 0), an.intg("y", 0), an.intg("z", 0));
                            Direction dir = parseDir(an.str("d", ""));
                            actions.add(ActionEvent.blockAction(type, pos, dir));
                        }
                    }
                }
                frames.add(new RecordingFrame(
                    fn.dbl("x", 0), fn.dbl("y", 0), fn.dbl("z", 0),
                    (float) fn.dbl("yaw", 0), (float) fn.dbl("pitch", 0),
                    fn.intg("sn", 0) == 1, fn.intg("sp", 0) == 1,
                    fn.intg("s", 0),
                    actions
                ));
            }
        }
        return frames.isEmpty() ? null : new Recording(name, author, created, mode, frames);
    }

    private static Direction parseDir(String name) {
        for (Direction dir : Direction.values()) {
            if (dir.name().equalsIgnoreCase(name)) {
                return dir;
            }
        }
        return Direction.UP;
    }

    private static String num(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e7) {
            return String.valueOf((long) value);
        }
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static String quote(String value) {
        if (value == null) {
            return "\"\"";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.append("\"").toString();
    }

    private static final class JsonNode {
        final java.util.Map<String, JsonNode> obj = new java.util.LinkedHashMap<>();
        final java.util.List<JsonNode> arr = new ArrayList<>();
        String strValue;
        double numValue;
        boolean isStr;
        boolean isNum;
        boolean isArr;

        static JsonNode parse(String json) {
            int[] pos = {0};
            return parseValue(json, pos);
        }

        private static JsonNode parseValue(String s, int[] p) {
            skipWs(s, p);
            if (p[0] >= s.length()) {
                return null;
            }
            char c = s.charAt(p[0]);
            if (c == '{') {
                JsonNode node = new JsonNode();
                p[0]++;
                skipWs(s, p);
                if (p[0] < s.length() && s.charAt(p[0]) == '}') {
                    p[0]++;
                    return node;
                }
                while (p[0] < s.length()) {
                    String key = parseString(s, p);
                    skipWs(s, p);
                    if (p[0] < s.length() && s.charAt(p[0]) == ':') {
                        p[0]++;
                    }
                    JsonNode value = parseValue(s, p);
                    if (value != null) {
                        node.obj.put(key, value);
                    }
                    skipWs(s, p);
                    if (p[0] < s.length() && s.charAt(p[0]) == ',') {
                        p[0]++;
                        continue;
                    }
                    if (p[0] < s.length() && s.charAt(p[0]) == '}') {
                        p[0]++;
                        break;
                    }
                    break;
                }
                return node;
            }
            if (c == '[') {
                JsonNode node = new JsonNode();
                node.isArr = true;
                p[0]++;
                skipWs(s, p);
                if (p[0] < s.length() && s.charAt(p[0]) == ']') {
                    p[0]++;
                    return node;
                }
                while (p[0] < s.length()) {
                    JsonNode value = parseValue(s, p);
                    if (value != null) {
                        node.arr.add(value);
                    }
                    skipWs(s, p);
                    if (p[0] < s.length() && s.charAt(p[0]) == ',') {
                        p[0]++;
                        continue;
                    }
                    if (p[0] < s.length() && s.charAt(p[0]) == ']') {
                        p[0]++;
                        break;
                    }
                    break;
                }
                return node;
            }
            if (c == '"') {
                JsonNode node = new JsonNode();
                node.isStr = true;
                node.strValue = parseString(s, p);
                return node;
            }
            int start = p[0];
            while (p[0] < s.length() && "0123456789-+.eE".indexOf(s.charAt(p[0])) >= 0) {
                p[0]++;
            }
            JsonNode node = new JsonNode();
            node.isNum = true;
            try {
                node.numValue = Double.parseDouble(s.substring(start, p[0]));
            } catch (NumberFormatException e) {
                node.numValue = 0;
            }
            return node;
        }

        private static String parseString(String s, int[] p) {
            if (p[0] < s.length() && s.charAt(p[0]) == '"') {
                p[0]++;
            }
            StringBuilder sb = new StringBuilder();
            while (p[0] < s.length()) {
                char c = s.charAt(p[0]);
                if (c == '"') {
                    p[0]++;
                    break;
                }
                if (c == '\\' && p[0] + 1 < s.length()) {
                    char next = s.charAt(p[0] + 1);
                    if (next == '"' || next == '\\') {
                        sb.append(next);
                        p[0] += 2;
                        continue;
                    }
                    if (next == 'n') {
                        sb.append('\n');
                        p[0] += 2;
                        continue;
                    }
                }
                sb.append(c);
                p[0]++;
            }
            return sb.toString();
        }

        private static void skipWs(String s, int[] p) {
            while (p[0] < s.length() && Character.isWhitespace(s.charAt(p[0]))) {
                p[0]++;
            }
        }

        String str(String key, String def) {
            JsonNode n = obj.get(key);
            return n != null && n.isStr ? n.strValue : def;
        }

        double dbl(String key, double def) {
            JsonNode n = obj.get(key);
            return n != null && n.isNum ? n.numValue : def;
        }

        int intg(String key, int def) {
            return (int) dbl(key, def);
        }

        long lng(String key, long def) {
            return (long) dbl(key, def);
        }

        List<JsonNode> list(String key) {
            JsonNode n = obj.get(key);
            return n != null && n.isArr ? n.arr : null;
        }
    }
}
