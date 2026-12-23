package io.github.vanillaideas.client.config;

import io.github.vanillaideas.client.BloodMoonClient;
import io.github.vanillaideas.client.FogClient;
import io.github.vanillaideas.config.IdeasConfig;
import net.minecraft.client.Minecraft;

import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;

import net.minecraft.client.server.IntegratedServer;

import net.minecraft.network.chat.Component;

public final class IdeasSettingsHome {
    private static final SystemToast.SystemToastId SAVE_ERROR = new SystemToast.SystemToastId();
    private IdeasSettingsHome() {}

    static Component label(String key) {
        return Component.translatable("config.vanilla_ideas." + key);
    }

    private static java.util.function.Consumer<IdeasConfig.Server> pendingSnapshot;

    public static void registerNetworking() {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            IdeasConfig.EditSnapshot.TYPE, (payload, context) -> {
                var pending = pendingSnapshot;
                pendingSnapshot = null;
                if (pending == null) return;
                IdeasConfig.Server draft;
                try {
                    draft = IdeasConfig.decodeServer(payload.json());
                } catch (RuntimeException invalid) {
                    return;
                }
                pending.accept(draft);
            });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT
            .register((handler, client) -> pendingSnapshot = null);
    }

    static Screen open(Screen parent) {
        Minecraft client = Minecraft.getInstance();
        boolean local = canEditServer(client);
        Screen screen = IdeasClothSettings.create(parent, local ? IdeasConfig.serverDraft() : null);
        pendingSnapshot = null;
        if (!local && client.player != null
            && client.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)
            && net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(IdeasConfig.EditRequest.TYPE)) {
            pendingSnapshot = draft -> {
                if (client.gui.screen() == screen) client.gui.setScreen(IdeasClothSettings.create(parent, draft));
            };
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new IdeasConfig.EditRequest(""));
        }
        return screen;
    }

    static void confirmReset(Screen parent, Screen current, boolean editServer) {
        Minecraft client = Minecraft.getInstance();
        client.gui.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                save(new IdeasConfig.Client(), editServer ? new IdeasConfig.Server() : null);
                client.gui.setScreen(open(parent));
            } else {
                client.gui.setScreen(current);
            }
        }, label("reset_all"), label(editServer ? "reset_confirm" : "reset_client_confirm")));
    }

    private static boolean canEditServer(Minecraft client) {
        return client.getConnection() == null || client.getSingleplayerServer() != null;
    }

    static void save(IdeasConfig.Client clientDraft, IdeasConfig.Server serverDraft) {
        Minecraft client = Minecraft.getInstance();
        IdeasConfig.Client previous = IdeasConfig.client();
        if (IdeasConfig.saveClient(clientDraft)) {
            if (previous.moonVisuals != clientDraft.moonVisuals || previous.moonIntensity != clientDraft.moonIntensity) {
                BloodMoonClient.refreshSettings(client);
            }
            if (previous.snowyLeaves != clientDraft.snowyLeaves && client.level != null) {
                client.levelExtractor.allChanged();
            }
            if (previous.fogVisuals != clientDraft.fogVisuals || previous.fogAudio != clientDraft.fogAudio
                || previous.fogAudioIntensity != clientDraft.fogAudioIntensity) {
                FogClient.refreshSettings(client);
            }
        } else {
            showSaveError(client, "local");
        }
        if (serverDraft == null) return;
        if (!canEditServer(client)) {
            if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(IdeasConfig.EditRequest.TYPE)) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new IdeasConfig.EditRequest(IdeasConfig.encodeServer(serverDraft)));
            }
            return;
        }
        IntegratedServer server = client.getSingleplayerServer();
        if (server == null) {
            if (!IdeasConfig.saveServer(serverDraft, null)) showSaveError(client, "server");
        } else {
            server.execute(() -> {
                if (!IdeasConfig.saveServer(serverDraft, server)) {
                    client.execute(() -> showSaveError(client, "server"));
                }
            });
        }
    }

    private static void showSaveError(Minecraft client, String scope) {
        SystemToast.addOrUpdate(client.gui.toastManager(), SAVE_ERROR, label("save_error"), label(scope));
    }
}
