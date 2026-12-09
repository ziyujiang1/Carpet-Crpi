package com.crpi.carpet;

import carpet.CarpetServer;
import carpet.CarpetExtension;
import carpet.api.settings.SettingsManager;
import carpet.utils.Translations;
import com.crpi.carpet.command.CrpiCommands;
import com.crpi.carpet.optimization.GolemProfiler;
import com.crpi.carpet.rule.RuleManager;
import com.mojang.brigadier.CommandDispatcher;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.CommandSourceStack;

public class CrpiCarpetExtension implements CarpetExtension, ModInitializer {
    private static final SettingsManager SETTINGS_MANAGER =
        new SettingsManager(CrpiReference.VERSION, CrpiReference.MOD_ID, "CRPI Carpet");

    static {
        SETTINGS_MANAGER.registerRuleObserver(RuleManager::onRuleChanged);
    }

    @Override
    public void onInitialize() {
        CarpetServer.manageExtension(this);
    }

    @Override
    public void onGameStarted() {
        SETTINGS_MANAGER.parseSettingsClass(CrpiSettings.class);
        RuleManager.init();
    }

    @Override
    public SettingsManager extensionSettingsManager() {
        return SETTINGS_MANAGER;
    }

    @Override
    public String version() {
        return CrpiReference.VERSION;
    }

    @Override
    public Map<String, String> canHasTranslations(String lang) {
        return Translations.getTranslationFromResourcePath("assets/" + CrpiReference.MOD_ID + "/lang/" + lang + ".json");
    }

    @Override
    public void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext commandRegistryAccess) {
        CrpiCommands.register(dispatcher);
        com.crpi.replaybot.command.ReplayBotCommands.register(dispatcher);
    }

    @Override
    public void onServerLoaded(MinecraftServer server) {
        com.crpi.replaybot.record.RecordingSessions.init(server.getSavePath(net.minecraft.world.level.storage.LevelResource.ROOT));
    }

    @Override
    public void onTick(MinecraftServer server) {
        GolemProfiler.tick(server);
        com.crpi.replaybot.engine.ReplayScheduler.tick(server);
    }

    @Override
    public void onServerClosed(MinecraftServer server) {
        com.crpi.replaybot.record.RecordingSessions.stopAll(true);
        com.crpi.replaybot.engine.ReplayScheduler.shutdown();
        com.crpi.replaybot.state.BotStateController.shutdown();
        GolemProfiler.reset();
    }
}
