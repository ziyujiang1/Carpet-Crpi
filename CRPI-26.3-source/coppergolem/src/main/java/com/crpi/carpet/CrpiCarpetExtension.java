package com.crpi.carpet;

import carpet.CarpetServer;
import carpet.CarpetExtension;
import carpet.api.settings.SettingsManager;
import carpet.utils.Translations;
import com.crpi.carpet.optimization.GolemProfiler;
import com.crpi.carpet.optimization.SpeedConfig;
import com.mojang.brigadier.CommandDispatcher;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;

public final class CrpiCarpetExtension implements CarpetExtension, ModInitializer {
    private static final SettingsManager SETTINGS = new SettingsManager(CrpiReference.VERSION, CrpiReference.MOD_ID, "CRPI Copper Golem");

    @Override
    public void onInitialize() {
        // This addon changes server-side copper-golem behavior. Keep the mod discoverable
        // on clients, but only register the Carpet extension on a dedicated/integrated server.
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER) {
            CarpetServer.manageExtension(this);
        }
    }

    @Override public void onGameStarted() { SETTINGS.parseSettingsClass(CrpiSettings.class); }
    @Override public SettingsManager extensionSettingsManager() { return SETTINGS; }
    @Override public String version() { return CrpiReference.VERSION; }
    @Override public Map<String, String> canHasTranslations(String lang) { return Translations.getTranslationFromResourcePath("assets/" + CrpiReference.MOD_ID + "/lang/" + lang + ".json"); }
    @Override public void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        dispatcher.register(net.minecraft.commands.Commands.literal("crpigolem")
            .then(net.minecraft.commands.Commands.literal("profile")
                .executes(ctx -> {
                    boolean enabled = !CrpiSettings.copperGolemProfiler; CrpiSettings.copperGolemProfiler = enabled; GolemProfiler.setEnabled(enabled);
                    ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Copper golem profiler: " + (enabled ? "ON" : "OFF")), false);
                    return 1;
                })
                .then(net.minecraft.commands.Commands.literal("reset").executes(ctx -> {
                    GolemProfiler.resetStats(); ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Copper golem profiler stats reset."), false); return 1;
                }))));
    }
    @Override public void onTick(MinecraftServer server) {
        SpeedConfig.set(CrpiSettings.copperGolemSorterSpeed);
        SpeedConfig.setNoPathfinding(CrpiSettings.copperGolemNoPathfinding);
        GolemProfiler.setEnabled(CrpiSettings.copperGolemProfiler);
        GolemProfiler.tick(server);
    }
    @Override public void onServerClosed(MinecraftServer server) { GolemProfiler.reset(); }
}
