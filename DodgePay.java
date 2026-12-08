
package net.dodgepay;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class DodgePay implements ClientModInitializer {

    private static long ggStart = 0;
    private static boolean ggActive = false;

    private static long wheelStart = 0;
    private static boolean wheelActive = false;

    private static List<String> wheelPlayers = new ArrayList<>();
    private static String winner = "";

    private static int startIndex = 0;
    private static int winnerIndex = 0;
    private static int totalSteps = 0;

    private static final long GG_DURATION = 5000;
    private static final long WHEEL_DURATION = 7000;

    private static final Random RANDOM = new Random();

    @Override
    public void onInitializeClient() {

        // COMMANDS
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {

            // /win
            dispatcher.register(
                ClientCommandManager.literal("win").executes(context -> {

                    ggStart = Util.getMillis();
                    ggActive = true;

                    Minecraft client = Minecraft.getInstance();

                    if (client.player != null) {
                        client.player.playSound(
                            SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
                            1.0F,
                            1.0F
                        );
                    }

                    context.getSource().sendFeedback(
                        Component.literal("§a§lDODGEWIN §7- GG animation!")
                    );

                    return 1;
                })
            );

            // /random
            dispatcher.register(
                ClientCommandManager.literal("random").executes(context -> {

                    startGiveaway();

                    if (wheelActive) {
                        context.getSource().sendFeedback(
                            Component.literal("§d§lDODGEWIN §7- Giveaway wheel started!")
                        );
                    } else {
                        context.getSource().sendFeedback(
                            Component.literal("§cNu există alți jucători în lista Tab!")
                        );
                    }

                    return 1;
                })
            );

        });

        // HUD ANIMATION
        HudElementRegistry.addLast(
            Identifier.fromNamespaceAndPath("dodgepay", "dodgewin"),
            DodgePay::renderHud
        );
    }

    private static void startGiveaway() {

        Minecraft client = Minecraft.getInstance();

        if (client.getConnection() == null || client.player == null) {
            wheelActive = false;
            return;
        }

        List<String> names = new ArrayList<>();

        for (PlayerInfo entry : client.getConnection().getListedOnlinePlayers()) {

            String name = entry.getProfile().getName();

            if (!name.equalsIgnoreCase(client.player.getName().getString())) {
                names.add(name);
            }
        }

        if (names.isEmpty()) {
            wheelActive = false;
            return;
        }

        wheelPlayers = List.copyOf(names);

        startIndex = RANDOM.nextInt(wheelPlayers.size());
        winnerIndex = RANDOM.nextInt(wheelPlayers.size());

        winner = wheelPlayers.get(winnerIndex);

        int difference = (winnerIndex - startIndex + wheelPlayers.size())
                % wheelPlayers.size();

        totalSteps = 55 + difference;

        wheelStart = Util.getMillis();
        wheelActive = true;

        client.player.playSound(
            SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
            1.0F,
            0.8F
        );
    }

    private static void renderHud(GuiGraphics graphics,
                                  net.minecraft.client.DeltaTracker deltaTracker) {

        Minecraft client = Minecraft.getInstance();

        if (client.player == null) {
            return;
        }

        long now = Util.getMillis();

        if (ggActive) {
            renderGG(graphics, client, now);
        }

        if (wheelActive) {
            renderWheel(graphics, client, now);
        }
    }

    // ------------------------------------------------
    // HUGE GG ANIMATION
    // ------------------------------------------------

    private static void renderGG(
            GuiGraphics graphics,
            Minecraft client,
            long now
    ) {

        long elapsed = now - ggStart;

        if (elapsed > GG_DURATION) {
            ggActive = false;
            return;
        }

        float progress = elapsed / (float) GG_DURATION;

        float scale;

        if (progress < 0.2F) {
            scale = progress / 0.2F;
        } else if (progress > 0.8F) {
            scale = (1.0F - progress) / 0.2F;
        } else {
            scale = 1.0F;
        }

        int centerX = client.getWindow().getGuiScaledWidth() / 2;
        int centerY = client.getWindow().getGuiScaledHeight() / 2;

        int alpha = (int) (Math.max(0, Math.min(1, scale)) * 255);

        int color = (alpha << 24) | 0x00FFFFFF;
        int glow = (alpha << 24) | 0x0000FFFF;

        graphics.fill(
            centerX - 150,
            centerY - 65,
            centerX + 150,
            centerY + 65,
            0x99000000
        );

        // Glow effect
        for (int i = 5; i >= 1; i--) {
            graphics.drawCenteredString(
                client.font,
                Component.literal("GG"),
                centerX,
                centerY - 35 - i,
                glow
            );

            graphics.drawCenteredString(
                client.font,
                Component.literal("GG"),
                centerX,
                centerY - 35 + i,
                glow
            );
        }

        // Main text
        graphics.drawCenteredString(
            client.font,
            Component.literal("GG"),
            centerX,
            centerY - 35,
            color
        );

        graphics.drawCenteredString(
            client.font,
            Component.literal("GOOD GAME!"),
            centerX,
            centerY + 20,
            0xFFFFD700
        );

        // Decorative particles
        for (int i = 0; i < 18; i++) {

            double angle = i * 0.35 + progress * 8;
            double radius = 75 + Math.sin(progress * 12 + i) * 20;

            int x = centerX + (int) (Math.cos(angle) * radius);
            int y = centerY + (int) (Math.sin(angle) * radius);

            graphics.fill(
                x,
                y,
                x + 4,
                y + 4,
                0xFFFFFF00
            );
        }
    }

    // ------------------------------------------------
    // GIVEAWAY WHEEL
    // ------------------------------------------------

    private static void renderWheel(
            GuiGraphics graphics,
            Minecraft client,
            long now
    ) {

        long elapsed = now - wheelStart;

        if (elapsed >= WHEEL_DURATION) {
            wheelActive = false;

            graphics.drawCenteredString(
                client.font,
                Component.literal("WINNER: " + winner),
                client.getWindow().getGuiScaledWidth() / 2,
                client.getWindow().getGuiScaledHeight() / 2 + 120,
                0xFFFFD700
            );

            return;
        }

        float progress = elapsed / (float) WHEEL_DURATION;

        // Ease-out: wheel gradually slows down.
        double eased = 1.0 - Math.pow(1.0 - progress, 3);

        int currentStep = (int) (eased * totalSteps);

        int currentIndex = (startIndex + currentStep)
                % wheelPlayers.size();

        int centerX = client.getWindow().getGuiScaledWidth() / 2;
        int centerY = client.getWindow().getGuiScaledHeight() / 2;

        int boxWidth = 300;
        int boxHeight = 220;

        int left = centerX - boxWidth / 2;
        int top = centerY - boxHeight / 2;

        // Main panel
        graphics.fill(
            left,
            top,
            left + boxWidth,
            top + boxHeight,
            0xEE101020
        );

        graphics.fill(
            left,
            top,
            left + boxWidth,
            top + 3,
            0xFFFF00FF
        );

        graphics.drawCenteredString(
            client.font,
            Component.literal("GIVEAWAY"),
            centerX,
            top + 14,
            0xFFFF55FF
        );

        graphics.drawCenteredString(
            client.font,
            Component.literal("WHO WILL WIN?"),
            centerX,
            top + 32,
            0xFFFFFFFF
        );

        // Five visible names
        for (int row = -2; row <= 2; row++) {

            int index = Math.floorMod(
                currentIndex + row,
                wheelPlayers.size()
            );

            String name = wheelPlayers.get(index);

            int y = centerY + row * 25 - 10;

            if (row == 0) {

                graphics.fill(
                    left + 15,
                    y - 4,
                    left + boxWidth - 15,
                    y + 18,
                    0xFF8A00FF
                );

                graphics.drawCenteredString(
                    client.font,
                    Component.literal("▶ " + name + " ◀"),
                    centerX,
                    y,
                    0xFFFFFFFF
                );

            } else {

                graphics.drawCenteredString(
                    client.font,
                    Component.literal(name),
                    centerX,
                    y,
                    0xFFAAAAAA
                );
            }
        }

        graphics.drawCenteredString(
            client.font,
            Component.literal("GOOD LUCK!"),
            centerX,
            top + boxHeight - 22,
            0xFFFFD700
        );

        // Final winner announcement
        if (progress > 0.88F) {

            graphics.fill(
                centerX - 125,
                top + boxHeight + 12,
                centerX + 125,
                top + boxHeight + 48,
                0xEE101020
            );

            graphics.drawCenteredString(
                client.font,
                Component.literal("WINNER: " + winner),
                centerX,
                top + boxHeight + 24,
                0xFFFFD700
            );
        }
    }
}
