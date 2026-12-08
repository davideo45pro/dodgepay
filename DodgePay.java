
package net.dodgepay;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

import com.mojang.brigadier.arguments.StringArgumentType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DodgePay implements ClientModInitializer {

    // Exact DodgeSMP message:
    // YOU RECEIVED 1,000 FROM DAVIDEO45.
    private static final Pattern PAY_PATTERN = Pattern.compile(
        "^\\s*YOU RECEIVED\\s+\\$?([\\d,]+(?:\\.\\d+)?\\s*[KMB]?)\\s+FROM\\s+([A-Za-z0-9_]{3,16})\\.?\\s*$",
        Pattern.CASE_INSENSITIVE
    );

    private static final List<Donation> donations = new ArrayList<>();

    private static class Donation {
        String name;
        String amount;
        int tier;
        long startTime;
        long id;

        Donation(String name, String amount, int tier, long id) {
            this.name = name;
            this.amount = amount;
            this.tier = tier;
            this.id = id;
            this.startTime = System.currentTimeMillis();
        }
    }

    private long nextId = 0;

    @Override
    public void onInitializeClient() {

        // IMPORTANT: GAME receives system messages AND actionbar messages.
        // Do not ignore overlay=true.
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            handleMessage(message.getString());
        });

        // Test commands: /dptest 10k, /dptest 100k, etc.
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
            dispatcher.register(
                ClientCommandManager.literal("dptest")
                    .then(ClientCommandManager.argument(
                        "amount", StringArgumentType.word()
                    ).executes(context -> {
                        addDonation(
                            "TestPlayer",
                            StringArgumentType.getString(context, "amount")
                        );
                        return 1;
                    }))
            )
        );

        HudElementRegistry.addLast(
            Identifier.fromNamespaceAndPath("dodgepay", "hud"),
            (graphics, delta) -> render(graphics)
        );
    }

    private void handleMessage(String message) {
        Matcher matcher = PAY_PATTERN.matcher(message.trim());

        if (matcher.matches()) {
            String amount = matcher.group(1);
            String username = matcher.group(2);

            addDonation(username, amount);
        }
    }

    private void addDonation(String username, String rawAmount) {

        String amount = rawAmount.toUpperCase()
            .replace(",", "")
            .replace(" ", "");

        BigDecimal multiplier = BigDecimal.ONE;

        if (amount.endsWith("K")) {
            multiplier = BigDecimal.valueOf(1_000);
            amount = amount.substring(0, amount.length() - 1);
        } else if (amount.endsWith("M")) {
            multiplier = BigDecimal.valueOf(1_000_000);
            amount = amount.substring(0, amount.length() - 1);
        } else if (amount.endsWith("B")) {
            multiplier = BigDecimal.valueOf(1_000_000_000L);
            amount = amount.substring(0, amount.length() - 1);
        }

        BigDecimal value;

        try {
            value = new BigDecimal(amount).multiply(multiplier);
        } catch (NumberFormatException exception) {
            return;
        }

        if (value.compareTo(BigDecimal.valueOf(10_000)) < 0) {
            return;
        }

        int tier;

        if (value.compareTo(BigDecimal.valueOf(100_000_000)) >= 0) {
            tier = 5;
        } else if (value.compareTo(BigDecimal.valueOf(10_000_000)) >= 0) {
            tier = 4;
        } else if (value.compareTo(BigDecimal.valueOf(1_000_000)) >= 0) {
            tier = 3;
        } else if (value.compareTo(BigDecimal.valueOf(100_000)) >= 0) {
            tier = 2;
        } else {
            tier = 1;
        }

        // Every donation gets its own animation. No queue!
        donations.add(new Donation(username, rawAmount, tier, nextId++));

        playDonationSound(tier);
    }

    private void playSound(SoundEvent event, float pitch) {
        Minecraft.getInstance().getSoundManager().play(
            SimpleSoundInstance.forUI(event, 1.0F, pitch)
        );
    }

    private void playDonationSound(int tier) {

        playSound(SoundEvents.PLAYER_LEVELUP, 1.0F);

        if (tier >= 2) {
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.0F);
        }

        if (tier >= 3) {
            playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.1F);
        }

        if (tier >= 4) {
            playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.9F);
        }

        if (tier >= 5) {
            playSound(SoundEvents.ENDER_DRAGON_GROWL, 1.0F);
        }
    }

    private void render(GuiGraphics g) {

        long now = System.currentTimeMillis();

        Iterator<Donation> iterator = donations.iterator();

        while (iterator.hasNext()) {
            Donation donation = iterator.next();
            float duration = donation.tier == 1 ? 7.0F : 10.0F;

            if ((now - donation.startTime) / 1000.0F > duration) {
                iterator.remove();
            }
        }

        int width = g.guiWidth();
        int height = g.guiHeight();

        int smallIndex = 0;
        int bigIndex = 0;

        for (Donation donation : donations) {

            float time = (now - donation.startTime) / 1000.0F;

            if (donation.tier == 1) {
                renderNotification(g, donation, time, width, smallIndex++);
            } else {
                renderBigAnimation(
                    g, donation, time, width, height, bigIndex++
                );
            }
        }
    }

    // 10K: animated notification.
    private void renderNotification(
        GuiGraphics g, Donation d, float time, int width, int index
    ) {

        var font = Minecraft.getInstance().font;

        String line = d.name + "  +$" + d.amount;

        int boxWidth = Math.min(font.width(line) + 25, width - 20);
        int x = width - boxWidth - 10;
        int y = 12 + index * 29;

        float slide = Math.min(1.0F, time * 5.0F);

        x += (int)((1.0F - slide) * boxWidth);

        int alpha = (int)(220 * Math.min(1.0F, Math.min(time * 4, (7 - time) * 2)));
        alpha = Math.max(0, Math.min(220, alpha));

        g.fill(x, y, x + boxWidth, y + 24, (alpha << 24) | 0x00101020);
        g.fill(x, y, x + 4, y + 24, 0xFF55FF55);

        g.drawString(font, line, x + 10, y + 8, 0xFFFFFFFF);
    }

    private void renderBigAnimation(
        GuiGraphics g, Donation d, float time,
        int width, int height, int index
    ) {

        int cardWidth = Math.min(420, width - 20);
        int cardHeight = 112;

        // Separate position for every simultaneous big donation.
        int column = index % 2;
        int row = index / 2;

        int x = column == 0
            ? width / 2 - cardWidth - 5
            : width / 2 + 5;

        if (index == 0) {
            x = (width - cardWidth) / 2;
        }

        int y = height / 2 - 60 + row * 120;

        if (index == 0) {
            y = height / 2 - 60;
        }

        y = Math.max(5, Math.min(y, height - cardHeight - 5));

        int borderColor = switch (d.tier) {
            case 2 -> 0xFFFFCC22;
            case 3 -> 0xFF44CCFF;
            case 4 -> 0xFFFF7722;
            default -> rainbow(time);
        };

        g.fill(x, y, x + cardWidth, y + cardHeight, 0xE0101025);
        g.fill(x, y, x + cardWidth, y + 3, borderColor);
        g.fill(x, y + cardHeight - 3, x + cardWidth, y + cardHeight, borderColor);

        switch (d.tier) {
            case 2 -> renderRoulette(g, d, time, x, y, cardWidth);
            case 3 -> renderSpaceship(g, d, time, x, y, cardWidth);
            case 4 -> renderMoonLanding(g, d, time, x, y, cardWidth);
            case 5 -> renderGalaxy(g, d, time, x, y, cardWidth);
        }
    }

    // 100K: spinning roulette and jackpot.
    private void renderRoulette(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width
    ) {

        int cx = x + width / 2;
        int cy = y + 54;

        centered(g, "JACKPOT ROULETTE!", cx, y + 10, 0xFFFFDD33);

        int[] colors = {
            0xFFFF3333, 0xFF33DD66, 0xFF3388FF,
            0xFFFFDD22, 0xFFCC44FF, 0xFFFFFFFF
        };

        int spin = time < 5
            ? (int)(time * 13)
            : 65;

        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {

                if (dx * dx + dy * dy > 16) continue;

                double angle = Math.atan2(dy, dx);
                int section = Math.floorMod(
                    (int)((angle + Math.PI) * 6 / (Math.PI * 2)) + spin,
                    6
                );

                g.fill(
                    cx + dx * 5, cy + dy * 5,
                    cx + dx * 5 + 5, cy + dy * 5 + 5,
                    colors[section]
                );
            }
        }

        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFFFFFFFF);

        String result = time > 5
            ? "★ JACKPOT! ★"
            : "SPINNING...";

        centered(
            g, result, cx, y + 91,
            time > 5 ? 0xFFFFDD22 : 0xFFFFFFFF
        );

        centered(
            g, d.name + " won with $" + d.amount,
            cx, y + 102, 0xFFFFFFFF
        );
    }

    // 1M: spaceship takes off and flies through space.
    private void renderSpaceship(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width
    ) {

        centered(g, "SPACE JOURNEY!", x + width / 2, y + 10, 0xFF55DDFF);

        drawStars(g, x, y, width, time);

        int travel = (int)(Math.min(1.0F, time / 8.0F) * (width - 100));

        int rx = x + 35 + travel;
        int ry = y + 49 + (int)(Math.sin(time * 4) * 5);

        // Rocket body and window.
        g.fill(rx, ry, rx + 30, ry + 12, 0xFFEEEEEE);
        g.fill(rx + 9, ry - 6, rx + 21, ry + 18, 0xFFFFFFFF);
        g.fill(rx + 12, ry - 2, rx + 18, ry + 5, 0xFF33CCFF);

        // Rocket wings.
        g.fill(rx, ry + 8, rx + 7, ry + 20, 0xFFFF4444);
        g.fill(rx + 23, ry + 8, rx + 30, ry + 20, 0xFFFF4444);

        // Animated flame.
        int flame = time % 0.25F < 0.12F
            ? 0xFFFFFF00
            : 0xFFFF5500;

        g.fill(rx + 11, ry + 18, rx + 20, ry + 27, flame);

        centered(
            g, d.name + " sent $" + d.amount,
            x + width / 2, y + 91, 0xFFFFFFFF
        );
    }

    // 10M: rocket lands on the moon.
    private void renderMoonLanding(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width
    ) {

        centered(g, "MOON LANDING!", x + width / 2, y + 10, 0xFFFFDD55);

        drawStars(g, x, y, width, time);

        int moonX = x + width - 75;
        int moonY = y + 57;

        // Moon.
        g.fill(moonX - 20, moonY - 15, moonX + 20, moonY + 15, 0xFFBBBBBB);
        g.fill(moonX - 13, moonY - 20, moonX + 13, moonY - 15, 0xFFEEEEEE);
        g.fill(moonX - 11, moonY + 15, moonX + 11, moonY + 20, 0xFF888888);

        int progress = (int)(Math.min(1.0F, time / 6.0F) * 55);

        int rx = x + 30 + progress;
        int ry = y + 29 + progress / 2;

        // Landing rocket.
        g.fill(rx, ry, rx + 22, ry + 12, 0xFFFFFFFF);
        g.fill(rx + 7, ry - 6, rx + 16, ry + 18, 0xFFDDDDDD);
        g.fill(rx + 9, ry - 2, rx + 14, ry + 5, 0xFF33CCFF);

        int flame = time % 0.25F < 0.12F
            ? 0xFFFFFF00
            : 0xFFFF5500;

        if (time < 7) {
            g.fill(rx + 9, ry + 18, rx + 15, ry + 26, flame);
        }

        centered(
            g, d.name + " reached the MOON! $" + d.amount,
            x + width / 2, y + 96, 0xFFFFFFFF
        );
    }

    // 100M: galaxy, stars and rainbow effects.
    private void renderGalaxy(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width
    ) {

        int cx = x + width / 2;
        int cy = y + 57;

        centered(g, "★ GALAXY GODLIKE ★", cx, y + 10, rainbow(time));

        drawStars(g, x, y, width, time);

        for (int i = 0; i < 18; i++) {

            double angle = time * 2.0 + i * Math.PI / 9;
            int radius = 15 + (i % 3) * 7;

            int px = cx + (int)(Math.cos(angle) * radius);
            int py = cy + (int)(Math.sin(angle) * radius);

            int color = rainbow(time + i * 0.06F);

            g.fill(px - 3, py - 3, px + 4, py + 4, color);
        }

        g.fill(cx - 5, cy - 5, cx + 6, cy + 6, 0xFFFFFFFF);

        centered(
            g, d.name + " donated $" + d.amount,
            cx, y + 96, 0xFFFFFFFF
        );
    }

    private void drawStars(
        GuiGraphics g, int x, int y, int width, float time
    ) {

        Random random = new Random(12345);

        for (int i = 0; i < 35; i++) {

            int sx = x + random.nextInt(Math.max(1, width));
            int sy = y + 25 + random.nextInt(65);

            if ((int)(time * 5 + i) % 2 == 0) {
                g.fill(sx, sy, sx + 2, sy + 2, 0xFFFFFFFF);
            }
        }
    }

    private void centered(
        GuiGraphics g, String text,
        int centerX, int y, int color
    ) {

        var font = Minecraft.getInstance().font;

        int textX = centerX - font.width(text) / 2;

        g.drawString(font, text, textX, y, color);
    }

    private static int rainbow(float value) {

        float hue = value % 1.0F;

        if (hue < 0) hue += 1.0F;

        return 0xFF000000 |
            java.awt.Color.HSBtoRGB(hue, 0.85F, 1.0F);
    }
}
