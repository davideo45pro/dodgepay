
package net.dodgepay;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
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

    private static final Minecraft client = Minecraft.getInstance();
    private static final Random random = new Random();

    // GG animation
    private static boolean ggActive = false;
    private static long ggStart = 0;
    private static final long GG_DURATION = 5000;

    // Giveaway wheel
    private static boolean wheelActive = false;
    private static long wheelStart = 0;
    private static final long WHEEL_DURATION = 7000;

    private static long wheelEndTime = 0;
    private static final long WHEEL_HOLD_DURATION = 5000;

    private static List<String> wheelPlayers = new ArrayList<>();

    private static int startIndex = 0;
    private static int winnerIndex = 0;
    private static int totalSteps = 0;

    @Override
    public void onInitializeClient() {

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {

            dispatcher.register(
                    ClientCommandManager.literal("win")
                            .executes(context -> {
                                startGG();
                                return 1;
                            })
            );

            dispatcher.register(
                    ClientCommandManager.literal("random")
                            .executes(context -> {
                                startGiveaway();
                                return 1;
                            })
            );
        });

        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("dodgepay", "dodgewin"),
                (graphics, deltaTracker) -> renderHud(graphics)
        );
    }

    private static void startGG() {
        if (client.player == null) return;

        ggActive = true;
        ggStart = Util.getMillis();

        client.player.playSound(
                SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
                1.0F,
                1.0F
        );
    }

    private static void startGiveaway() {

        if (client.player == null || client.getConnection() == null) return;

        wheelPlayers.clear();

        for (PlayerInfo entry : client.getConnection().getListedOnlinePlayers()) {
            String name = entry.getProfile().name();

            if (!name.equals(client.player.getGameProfile().getName())) {
                wheelPlayers.add(name);
            }
        }

        if (wheelPlayers.isEmpty()) {
            client.player.displayClientMessage(
                    Component.literal("§cNu există alți jucători online!"),
                    false
            );
            return;
        }

        startIndex = random.nextInt(wheelPlayers.size());
        winnerIndex = random.nextInt(wheelPlayers.size());

        int difference = Math.floorMod(
                winnerIndex - startIndex,
                wheelPlayers.size()
        );

        totalSteps = 12 * wheelPlayers.size() + difference;

        wheelStart = Util.getMillis();
        wheelEndTime = 0;
        wheelActive = true;
    }

    private static void renderHud(GuiGraphics graphics) {
        renderGG(graphics);
        renderWheel(graphics);
    }

    private static void renderGG(GuiGraphics graphics) {

        if (!ggActive) return;

        long now = Util.getMillis();
        long elapsed = now - ggStart;

        if (elapsed >= GG_DURATION) {
            ggActive = false;
            return;
        }

        float progress = elapsed / (float) GG_DURATION;

        float alpha;

        if (progress < 0.2F) {
            alpha = progress / 0.2F;
        } else if (progress > 0.75F) {
            alpha = (1.0F - progress) / 0.25F;
        } else {
            alpha = 1.0F;
        }

        alpha = Math.max(0.0F, Math.min(1.0F, alpha));

        int alphaValue = (int) (alpha * 255);
        int color = (alphaValue << 24) | 0xFFFFFF;

        int centerX = graphics.guiWidth() / 2;
        int centerY = graphics.guiHeight() / 2;

        graphics.pose().pushMatrix();
        graphics.pose().translate((float) centerX, (float) centerY);
        graphics.pose().scale(5.0F, 5.0F);

        graphics.drawCenteredString(
                client.font,
                "GG",
                0,
                -client.font.lineHeight / 2,
                color
        );

        graphics.pose().popMatrix();
    }

    private static void renderWheel(GuiGraphics graphics) {

        if (!wheelActive || wheelPlayers.isEmpty()) return;

        long now = Util.getMillis();
        long elapsed = now - wheelStart;

        boolean spinning = elapsed < WHEEL_DURATION;

        if (!spinning && wheelEndTime == 0) {
            wheelEndTime = now;

            if (client.player != null) {
                client.player.playSound(
                        SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
                        1.0F,
                        1.2F
                );
            }
        }

        if (!spinning && now - wheelEndTime >= WHEEL_HOLD_DURATION) {
            wheelActive = false;
            wheelEndTime = 0;
            return;
        }

        float progress = Math.min(
                1.0F,
                elapsed / (float) WHEEL_DURATION
        );

        double eased = 1.0 - Math.pow(1.0 - progress, 4);

        int currentStep;

        if (spinning) {
            currentStep = (int) Math.floor(eased * totalSteps);
        } else {
            currentStep = totalSteps;
        }

        int currentIndex = Math.floorMod(
                startIndex + currentStep,
                wheelPlayers.size()
        );

        String selectedName = wheelPlayers.get(currentIndex);

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();

        int panelWidth = 340;
        int panelHeight = 125;

        int x = (screenWidth - panelWidth) / 2;
        int y = screenHeight / 2 - 65;

        // Panel background
        graphics.fill(
                x,
                y,
                x + panelWidth,
                y + panelHeight,
                0xDD101018
        );

        // Border
        graphics.fill(x, y, x + panelWidth, y + 2, 0xFFFFD700);
        graphics.fill(x, y + panelHeight - 2, x + panelWidth, y + panelHeight, 0xFFFFD700);
        graphics.fill(x, y, x + 2, y + panelHeight, 0xFFFFD700);
        graphics.fill(x + panelWidth - 2, y, x + panelWidth, y + panelHeight, 0xFFFFD700);

        // Title
        graphics.drawCenteredString(
                client.font,
                "GIVEAWAY",
                screenWidth / 2,
                y + 13,
                0xFFFFD700
        );

        // Selected player
        int nameColor = spinning ? 0xFFFFFFFF : 0xFF55FF55;

        graphics.pose().pushMatrix();
        graphics.pose().translate((float) (screenWidth / 2), (float) (y + 60));

        float scale = 2.0F;
        graphics.pose().scale(scale, scale);

        graphics.drawCenteredString(
                client.font,
                selectedName,
                0,
                0,
                nameColor
        );

        graphics.pose().popMatrix();

        // Status
        String status = spinning ? "ROLLING..." : "ROLL COMPLETE";

        graphics.drawCenteredString(
                client.font,
                status,
                screenWidth / 2,
                y + 96,
                spinning ? 0xFFAAAAAA : 0xFF55FF55
        );

        // Small indicator
        graphics.drawCenteredString(
                client.font,
                "◆",
                screenWidth / 2,
                y + 42,
                0xFFFFD700
        );
    }
}
