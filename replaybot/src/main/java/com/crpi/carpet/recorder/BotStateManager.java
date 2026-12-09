package com.crpi.carpet.recorder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.TeamColor;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fine-grained fake player state management: godmode, invisibility, no-clip,
 * game mode lock and glowing outline (via a colored team).
 */
public final class BotStateManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("crpi-carpet");
    private static final Map<String, BotState> states = new HashMap<>();

    private BotStateManager() {
    }

    public static final class BotState {
        public boolean godmode;
        public boolean invisible;
        public boolean noClip;
        public GameType lockedMode;
        public String glowColor;

        public BotState(boolean godmode, boolean invisible, boolean noClip, GameType lockedMode, String glowColor) {
            this.godmode = godmode;
            this.invisible = invisible;
            this.noClip = noClip;
            this.lockedMode = lockedMode;
            this.glowColor = glowColor;
        }
    }

    public static boolean hasState(String botName) {
        return states.containsKey(botName);
    }

    public static BotState getState(String botName) {
        return states.get(botName);
    }

    public static void reset(MinecraftServer server, ServerPlayer bot) {
        String botName = bot.getGameProfile().name();
        states.remove(botName);
        applyAll(server, bot, defaultState());
    }

    private static BotState defaultState() {
        return new BotState(
            RecordingConfig.defaultGodmode(),
            false,
            false,
            parseGameMode(RecordingConfig.defaultGamemode()),
            null
        );
    }

    public static void shutdown() {
        states.clear();
    }

    /** Applies a state to a bot and stores it. */
    public static void apply(MinecraftServer server, ServerPlayer bot, BotState state) {
        states.put(bot.getGameProfile().name(), state);
        applyAll(server, bot, state);
    }

    /** Applies the currently stored state (or defaults) to a bot. */
    public static void refresh(ServerPlayer bot) {
        BotState state = states.get(bot.getGameProfile().name());
        if (state == null) {
            state = defaultState();
        }
        applyAll(((net.minecraft.server.level.ServerLevel) bot.level()).getServer(), bot, state);
    }

    private static void applyAll(MinecraftServer server, ServerPlayer bot, BotState state) {
        bot.setInvulnerable(state.godmode);
        bot.setInvisible(state.invisible);
        bot.noClip = state.noClip;
        if (state.lockedMode != null && bot.gameMode.getGameModeForPlayer() != state.lockedMode) {
            bot.setGameMode(state.lockedMode);
        }
        applyGlow(server, bot, state.glowColor);
    }

    private static void applyGlow(MinecraftServer server, ServerPlayer bot, String color) {
        // team names are limited to 16 chars; use a short hash-based name
        String teamName = "cg" + Integer.toHexString(bot.getGameProfile().name().hashCode());
        Scoreboard scoreboard = server.getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (color == null || color.isEmpty() || color.equals("false")) {
            bot.setGlowing(false);
            if (team != null) {
                scoreboard.removePlayerTeam(team);
            }
            return;
        }
        if (team == null) {
            team = scoreboard.addPlayerTeam(teamName);
        }
        TeamColor teamColor = TeamColor.byName(color.toLowerCase(java.util.Locale.ROOT));
        team.setColor(java.util.Optional.of(teamColor == null ? TeamColor.WHITE : teamColor));
        scoreboard.addPlayerToTeam(bot.getGameProfile().name(), team);
        bot.setGlowing(true);
    }

    // ---- states.json config loading ----

    /** Loads a states.json config file and applies it to the bot. */
    public static boolean applyConfig(MinecraftServer server, ServerPlayer bot, Path file) {
        if (!Files.exists(file)) {
            return false;
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            BotState state = parseConfig(json);
            if (state == null) {
                return false;
            }
            apply(server, bot, state);
            return true;
        } catch (IOException e) {
            LOGGER.error("[CRPI] Failed to read states config {}", file, e);
            return false;
        }
    }

    public static Path stateConfigDir(Path worldDir) {
        return worldDir.resolve(RecordingConfig.stateConfigPath());
    }

    private static BotState parseConfig(String json) {
        // minimal JSON object parsing for the documented states.json keys
        Map<String, String> values = new HashMap<>();
        int i = 0;
        while (i < json.length()) {
            int keyStart = json.indexOf('"', i);
            if (keyStart < 0) {
                break;
            }
            int keyEnd = json.indexOf('"', keyStart + 1);
            if (keyEnd < 0) {
                break;
            }
            String key = json.substring(keyStart + 1, keyEnd);
            int colon = json.indexOf(':', keyEnd);
            if (colon < 0) {
                break;
            }
            int valueStart = colon + 1;
            while (valueStart < json.length() && Character.isWhitespace(json.charAt(valueStart))) {
                valueStart++;
            }
            String value;
            if (valueStart < json.length() && json.charAt(valueStart) == '"') {
                int valueEnd = json.indexOf('"', valueStart + 1);
                if (valueEnd < 0) {
                    break;
                }
                value = json.substring(valueStart + 1, valueEnd);
                i = valueEnd + 1;
            } else {
                int valueEnd = valueStart;
                while (valueEnd < json.length() && json.charAt(valueEnd) != ',' && json.charAt(valueEnd) != '}') {
                    valueEnd++;
                }
                value = json.substring(valueStart, valueEnd).trim();
                i = valueEnd;
            }
            values.put(key, value);
        }
        if (values.isEmpty()) {
            return null;
        }
        BotState state = new BotState(
            parseBool(values.get("godmode"), RecordingConfig.defaultGodmode()),
            parseBool(values.get("invisible"), false),
            parseBool(values.get("collision") == null ? null : String.valueOf(!parseBool(values.get("collision"), true)), false),
            parseGameMode(values.get("gamemode")),
            values.getOrDefault("glowing", null)
        );
        return state;
    }

    private static boolean parseBool(String value, boolean def) {
        if (value == null) {
            return def;
        }
        return "true".equalsIgnoreCase(value);
    }

    private static GameType parseGameMode(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(java.util.Locale.ROOT)) {
            case "survival" -> GameType.SURVIVAL;
            case "creative" -> GameType.CREATIVE;
            case "adventure" -> GameType.ADVENTURE;
            case "spectator" -> GameType.SPECTATOR;
            default -> null;
        };
    }
}
