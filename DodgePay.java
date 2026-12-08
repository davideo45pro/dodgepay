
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

    private static final Random RANDOM = new Random();

    private static boolean ggActive = false;
    private static long ggStart = 0;
    private static final long GG_DURATION = 5000;

    private static boolean wheelActive = false;
    private static long wheelStart = 0;
    private static final long WHEEL_DURATION = 7000;

    private static boolean winnerActive = false;
    private static long winnerStart = 0;
    private static final long WINNER_DURATION = 3000;

    private static List<String> wheelPlayers = new ArrayList<>();
    private static String winner = "";

    private static int startIndex = 0;
    private static int totalSteps = 0;

    @Override
    public void onInitializeClient() {

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {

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
                        Component.literal("§aDodgeWin: GG!")
                    );

                    return 1;
                })
            );

            dispatcher.register(
                ClientCommandManager.literal("random").executes(context -> {

                    startGiveaway();

                    if (wheelActive) {
                        context.getSource().sendFeedback(
                            Component.literal("§dDodgeWin: Giveaway started!")
                        );
                    } else {
                        context.getSource().sendFeedback(
                            Component.literal("§cNo other players found!")
                        );
                    }

                    return 1;
                })
            );
        });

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

            String name = entry.getProfile().name();

            if (!name.equalsIgnoreCase(client.player.getName().getString())) {
                names.add(name);
            }
        }

        if (names.isEmpty()) {
            wheelActive = false;
            return;
        }

        wheelPlayers = List.copyOf(names);

        int startIndexLocal = RANDOM.nextInt(wheelPlayers.size());
        int winnerIndex = RANDOM.nextInt(wheelPlayers.size());

        winner = wheelPlayers.get(winnerIndex);

        startIndex = startIndexLocal;

        int difference = Math.floorMod(
            winnerIndex - startIndex,
            wheelPlayers.size()
        );

        // 12 complete rotations and exact landing on winner.
        totalSteps = 12 * wheelPlayers.size() + difference;

        wheelStart = Util.getMillis();

        wheelActive = true;
        winnerActive = false;

        client.player.playSound(
            SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
            1.0F,
            0.8F
        );
    }

    private static void renderHud(
        GuiGraphics graphics,
        net.minecraft.client.DeltaTracker deltaTracker
    ) {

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

        if (winnerActive) {
            renderWinner(graphics, client, now);
        }
    }

    // =========================================
    // GG ANIMATION
    // =========================================

    private static void renderGG(
        GuiGraphics graphics,
        Minecraft client,
        long now
    ) {

        long elapsed = now - ggStart;

        if (elapsed >= GG_DURATION) {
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

        float textScale = 5.0F * scale;

        int alpha = (int) (Math.max(0, Math.min(1, scale)) * 255);
        int color = (alpha << 24) | 0x00FFFFFF;

        graphics.pose().pushMatrix();

        graphics.pose().translate(
            (float) centerX,
            (float) centerY
        );

        graphics.pose().scale(textScale, textScale);

        graphics.drawCenteredString(
            client.font,
            Component.literal("GG"),
            0,
            -client.font.lineHeight / 2,
            color
        );

        graphics.pose().popMatrix();
    }

    // =========================================
    // GIVEAWAY WHEEL
    // =========================================

    private static void renderWheel(
        GuiGraphics graphics,
        Minecraft client,
        long now
    ) {

        long elapsed = now - wheelStart;

        int centerX = client.getWindow().getGuiScaledWidth() / 2;
        int centerY = client.getWindow().getGuiScaledHeight() / 2;

        if (elapsed >= WHEEL_DURATION) {

            wheelActive = false;
            winnerActive = true;
            winnerStart = now;

            if (client.player != null) {
                client.player.playSound(
                    SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
                    1.0F,
                    1.2F
                );
            }

            return;
        }

        float progress = elapsed / (float) WHEEL_DURATION;

        double eased = 1.0 - Math.pow(1.0 - progress, 4);

        int currentStep = (int) Math.floor(eased * totalSteps);

        // At the end, force the exact winning index.
        if (progress >= 0.999F) {
            currentStep = totalSteps;
        }

        int currentIndex = Math.floorMod(
            startIndex + currentStep,
            wheelPlayers.size()
        );

        int boxWidth = 340;
        int boxHeight = 230;

        int left = centerX - boxWidth / 2;
        int top = centerY - boxHeight / 2;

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
            top + 4,
            0xFFFF00FF
        );

        graphics.drawCenteredString(
            client.font,
            Component.literal("GIVEAWAY"),
            centerX,
            top + 15,
            0xFFFF55FF
        );

        graphics.drawCenteredString(
            client.font,
            Component.literal("WHO WILL WIN?"),
            centerX,
            top + 35,
            0xFFFFFFFF
        );

        for (int row = -2; row <= 2; row++) {

            int index = Math.floorMod(
                currentIndex + row,
                wheelPlayers.size()
            );

            String name = wheelPlayers.get(index);

            int y = centerY + row * 27 - 10;

            if (row == 0) {

                graphics.fill(
                    left + 15,
                    y - 5,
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
    }

    // =========================================
    // WINNER SCREEN - 3 SECONDS
    // =========================================

    private static void renderWinner(
        GuiGraphics graphics,
        Minecraft client,
        long now
    ) {

        long elapsed = now - winnerStart;

        if (elapsed >= WINNER_DURATION) {
            winnerActive = false;
            return;
        }

        float progress = elapsed / (float) WINNER_DURATION;

        float scale;

        if (progress < 0.2F) {
            scale = progress / 0.2F;
        } else {
            scale = 1.0F;
        }

        int centerX = client.getWindow().getGuiScaledWidth() / 2;
        int centerY = client.getWindow().getGuiScaledHeight() / 2;

        graphics.fill(
            centerX - 175,
            centerY - 55,
            centerX + 175,
            centerY + 55,
            0xEE101020
        );

        graphics.fill(
            centerX - 175,
            centerY - 55,
            centerX + 175,
            centerY - 51,
            0xFFFFD700
        );

        graphics.drawCenteredString(
            client.font,
            Component.literal("GIVEAWAY WINNER"),
            centerX,
            centerY - 35,
            0xFFFFD700
        );

        graphics.pose().pushMatrix();

        graphics.pose().translate(
            (float) centerX,
            (float) (centerY + 5)
        );

        graphics.pose().scale(
            scale * 1.5F,
            scale * 1.5F
        );

        graphics.drawCenteredString(
            client.font,
            Component.literal(winner),
            0,
            -client.font.lineHeight / 2,
            0xFFFFFFFF
        );

        graphics.pose().popMatrix();
    }
}
