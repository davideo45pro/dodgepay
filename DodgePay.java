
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

    // Flexible detection: tolerates formatting around the payment message.
    private static final Pattern PAY_PATTERN = Pattern.compile(
        "YOU RECEIVED\\s+\\$?([\\d,]+(?:\\.\\d+)?)\\s*([KMB]?)\\s+FROM\\s+([A-Za-z0-9_]{1,16})",
        Pattern.CASE_INSENSITIVE
    );

    private static final List<Donation> donations = new ArrayList<>();

    private static long nextId = 0;
    private static boolean debug = false;

    // Avoid processing the same message twice if it arrives through
    // both the game-message and chat events.
    private static String lastMessage = "";
    private static long lastMessageTime = 0;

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

    @Override
    public void onInitializeClient() {

        // System messages, including overlay/actionbar messages.
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String text = message.getString();

            if (debug) {
                System.out.println("[DodgePay GAME overlay=" + overlay + "] " + text);
            }

            handleMessage(text);
        });

        // Also listen for normal chat messages.
        ClientReceiveMessageEvents.CHAT.register(
            (message, signedMessage, sender, params, receptionTimestamp) -> {
                String text = message.getString();

                if (debug) {
                    System.out.println("[DodgePay CHAT] " + text);
                }

                handleMessage(text);
            }
        );

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {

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
            );

            dispatcher.register(
                ClientCommandManager.literal("dpdebug")
                    .executes(context -> {
                        debug = !debug;

                        Minecraft.getInstance().execute(() -> {
                            Minecraft.getInstance().gui.getChat().addMessage(
                                net.minecraft.network.chat.Component.literal(
                                    debug
                                        ? "§a[DodgePay] Debug ON - check your game log."
                                        : "§c[DodgePay] Debug OFF."
                                )
                            );
                        });

                        return 1;
                    })
            );
        });

        HudElementRegistry.addLast(
            Identifier.fromNamespaceAndPath("dodgepay", "hud"),
            (graphics, delta) -> render(graphics)
        );
    }

    private static void handleMessage(String message) {

        long now = System.currentTimeMillis();

        // Prevent duplicate processing from two message events.
        if (message.equals(lastMessage) && now - lastMessageTime < 700) {
            return;
        }

        Matcher matcher = PAY_PATTERN.matcher(message);

        if (matcher.find()) {

            lastMessage = message;
            lastMessageTime = now;

            String number = matcher.group(1);
            String suffix = matcher.group(2);
            String username = matcher.group(3);

            addDonation(username, number + suffix);
        }
    }

    private static void addDonation(String username, String rawAmount) {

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

        synchronized (donations) {
            donations.add(new Donation(username, rawAmount, tier, nextId++));
        }

        playDonationSound(tier);
    }

    private static void playSound(SoundEvent event, float pitch) {
        Minecraft.getInstance().getSoundManager().play(
            SimpleSoundInstance.forUI(event, 1.0F, pitch)
        );
    }

    private static void playDonationSound(int tier) {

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

    private static void render(GuiGraphics g) {

        long now = System.currentTimeMillis();

        synchronized (donations) {

            Iterator<Donation> iterator = donations.iterator();

            while (iterator.hasNext()) {
                Donation d = iterator.next();
                float duration = d.tier == 1 ? 7.0F : 12.0F;

                if ((now - d.startTime) / 1000.0F > duration) {
                    iterator.remove();
                }
            }

            int width = g.guiWidth();
            int height = g.guiHeight();

            int smallIndex = 0;
            int bigIndex = 0;

            for (Donation d : donations) {

                float time = (now - d.startTime) / 1000.0F;

                if (d.tier == 1) {
                    renderNotification(g, d, time, width, smallIndex++);
                } else {
                    renderBigAnimation(
                        g, d, time, width, height, bigIndex++
                    );
                }
            }
        }
    }

    // 10K: small sliding notification.
    private static void renderNotification(
        GuiGraphics g, Donation d, float time, int width, int index
    ) {

        var font = Minecraft.getInstance().font;

        String line = d.name + "  +$" + d.amount;

        int boxWidth = Math.min(font.width(line) + 25, width - 20);
        int x = width - boxWidth - 10;
        int y = 12 + index * 29;

        float slide = Math.min(1.0F, time * 5.0F);
        x += (int)((1.0F - slide) * boxWidth);

        int alpha = (int)(220 * Math.min(
            1.0F, Math.min(time * 4, (7 - time) * 2)
        ));

        alpha = Math.max(0, Math.min(220, alpha));

        g.fill(x, y, x + boxWidth, y + 24, (alpha << 24) | 0x00101020);
        g.fill(x, y, x + 4, y + 24, 0xFF55FF55);

        g.drawString(font, line, x + 10, y + 8, 0xFFFFFFFF);
    }

    // 100K+: large shoutout animation.
    private static void renderBigAnimation(
        GuiGraphics g, Donation d, float time,
        int width, int height, int index
    ) {

        int cardWidth = Math.min(440, width - 20);
        int cardHeight = 150;

        int column = index % 2;
        int row = index / 2;

        int x = column == 0
            ? width / 2 - cardWidth - 5
            : width / 2 + 5;

        if (index == 0) {
            x = (width - cardWidth) / 2;
        }

        int y = height / 2 - 75 + row * 160;

        if (index == 0) {
            y = height / 2 - 75;
        }

        y = Math.max(5, Math.min(y, height - cardHeight - 5));

        int borderColor = switch (d.tier) {
            case 2 -> 0xFFFFCC22;
            case 3 -> 0xFF44CCFF;
            case 4 -> 0xFFFF7722;
            default -> rainbow(time);
        };

        // Flash effect on arrival.
        if (time < 0.6F) {
            int flashAlpha = (int)((1.0F - time / 0.6F) * 65);
            g.fill(
                0, 0, width, height,
                (flashAlpha << 24) | 0x00FFFFFF
            );
        }

        // Background and animated border.
        g.fill(x - 2, y - 2, x + cardWidth + 2, y + cardHeight + 2, borderColor);
        g.fill(x, y, x + cardWidth, y + cardHeight, 0xF0101028);

        // Shining top and bottom lines.
        g.fill(x, y, x + cardWidth, y + 4, borderColor);
        g.fill(x, y + cardHeight - 4, x + cardWidth, y + cardHeight, borderColor);

        // More effects for higher donations.
        renderParticles(g, d, time, x, y, cardWidth, cardHeight);

        switch (d.tier) {
            case 2 -> renderRoulette(g, d, time, x, y, cardWidth);
            case 3 -> renderSpaceship(g, d, time, x, y, cardWidth);
            case 4 -> renderMoonLanding(g, d, time, x, y, cardWidth);
            case 5 -> renderGalaxy(g, d, time, x, y, cardWidth);
        }

        renderShoutout(g, d, time, x, y, cardWidth);
    }

    // Main shoutout for every 100K+ donation.
    private static void renderShoutout(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width
    ) {

        int cx = x + width / 2;

        int color = switch (d.tier) {
            case 2 -> 0xFFFFDD33;
            case 3 -> 0xFF55EEFF;
            case 4 -> 0xFFFF8833;
            default -> rainbow(time * 0.5F);
        };

        String title = switch (d.tier) {
            case 2 -> "★ HUGE SHOUTOUT! ★";
            case 3 -> "✦ MEGA SHOUTOUT! ✦";
            case 4 -> "⚡ INSANE SHOUTOUT! ⚡";
            default -> "★ LEGENDARY SHOUTOUT ★";
        };

        int pulse = (int)(Math.sin(time * 7) * 2);

        centered(g, title, cx, y + 12 + pulse, color);

        // Large username.
        centered(
            g,
            d.name,
            cx,
            y + 36,
            d.tier == 5 ? rainbow(time * 0.7F) : 0xFFFFFFFF
        );

        // Donation amount.
        centered(
            g,
            "$" + d.amount,
            cx,
            y + 55,
            color
        );

        String message = switch (d.tier) {
            case 2 -> "THANK YOU FOR THE SUPPORT!";
            case 3 -> "ABSOLUTE LEGEND!";
            case 4 -> "YOU ARE INSANE!";
            default -> "THE ULTIMATE LEGEND!";
        };

        centered(g, message, cx, y + 135, 0xFFFFFFFF);
    }

    // Animated particles around the shoutout.
    private static void renderParticles(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width, int height
    ) {

        int count = switch (d.tier) {
            case 2 -> 18;
            case 3 -> 30;
            case 4 -> 48;
            default -> 75;
        };

        Random random = new Random(d.id * 9999L);

        for (int i = 0; i < count; i++) {

            float speed = 15 + random.nextFloat() * 45;
            float offset = random.nextFloat() * 6.0F;

            float px = random.nextFloat() * width;
            float py = random.nextFloat() * height;

            py += (time * speed + offset * 10) % height;

            int size = d.tier >= 4 ? 3 : 2;
            int color = d.tier == 5
                ? rainbow(time * 0.4F + i * 0.025F)
                : switch (d.tier) {
                    case 2 -> 0xFFFFDD44;
                    case 3 -> 0xFF55DDFF;
                    case 4 -> 0xFFFF7733;
                    default -> 0xFFFFFFFF;
                };

            g.fill(
                x + (int)px,
                y + (int)py,
                x + (int)px + size,
                y + (int)py + size,
                color
            );
        }

        // Extra energy rings for the biggest donations.
        if (d.tier >= 4) {

            int cx = x + width / 2;
            int cy = y + 82;

            for (int i = 0; i < 12; i++) {

                double angle = time * 2 + i * Math.PI / 6;
                int radius = 30 + (int)(Math.sin(time * 4 + i) * 8);

                int px = cx + (int)(Math.cos(angle) * radius);
                int py = cy + (int)(Math.sin(angle) * radius);

                int color = d.tier == 5
                    ? rainbow(time + i * 0.08F)
                    : 0xFFFF8833;

                g.fill(px - 2, py - 2, px + 3, py + 3, color);
            }
        }
    }

    // 100K: spinning roulette.
    private static void renderRoulette(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width
    ) {

        int cx = x + width / 2;
        int cy = y + 91;

        int[] colors = {
            0xFFFF3333, 0xFF33DD66, 0xFF3388FF,
            0xFFFFDD22, 0xFFCC44FF, 0xFFFFFFFF
        };

        int spin = time < 5 ? (int)(time * 13) : 65;

        for (int dy = -3; dy <= 3; dy++) {
            for (int dx = -3; dx <= 3; dx++) {

                if (dx * dx + dy * dy > 9) continue;

                double angle = Math.atan2(dy, dx);

                int section = Math.floorMod(
                    (int)((angle + Math.PI) * 6 / (Math.PI * 2)) + spin,
                    6
                );

                g.fill(
                    cx + dx * 4,
                    cy + dy * 4,
                    cx + dx * 4 + 4,
                    cy + dy * 4 + 4,
                    colors[section]
                );
            }
        }

        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFFFFFFFF);

        centered(
            g,
            time > 5 ? "★ JACKPOT! ★" : "SPINNING...",
            cx,
            y + 111,
            0xFFFFDD22
        );
    }

    // 1M: spaceship takes off.
    private static void renderSpaceship(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width
    ) {

        drawStars(g, x, y, width, time);

        int travel = (int)(
            Math.min(1.0F, time / 8.0F) * (width - 100)
        );

        int rx = x + 35 + travel;
        int ry = y + 91 + (int)(Math.sin(time * 4) * 5);

        g.fill(rx, ry, rx + 30, ry + 12, 0xFFEEEEEE);
        g.fill(rx + 9, ry - 6, rx + 21, ry + 18, 0xFFFFFFFF);
        g.fill(rx + 12, ry - 2, rx + 18, ry + 5, 0xFF33CCFF);

        g.fill(rx, ry + 8, rx + 7, ry + 20, 0xFFFF4444);
        g.fill(rx + 23, ry + 8, rx + 30, ry + 20, 0xFFFF4444);

        int flame = time % 0.25F < 0.12F
            ? 0xFFFFFF00
            : 0xFFFF5500;

        g.fill(rx + 11, ry + 18, rx + 20, ry + 27, flame);
    }

    // 10M: moon landing.
    private static void renderMoonLanding(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width
    ) {

        drawStars(g, x, y, width, time);

        int moonX = x + width - 65;
        int moonY = y + 92;

        g.fill(moonX - 20, moonY - 15, moonX + 20, moonY + 15, 0xFFBBBBBB);
        g.fill(moonX - 13, moonY - 20, moonX + 13, moonY - 15, 0xFFEEEEEE);
        g.fill(moonX - 11, moonY + 15, moonX + 11, moonY + 20, 0xFF888888);

        int progress = (int)(
            Math.min(1.0F, time / 6.0F) * 55
        );

        int rx = x + 30 + progress;
        int ry = y + 65 + progress / 2;

        g.fill(rx, ry, rx + 22, ry + 12, 0xFFFFFFFF);
        g.fill(rx + 7, ry - 6, rx + 16, ry + 18, 0xFFDDDDDD);
        g.fill(rx + 9, ry - 2, rx + 14, ry + 5, 0xFF33CCFF);

        int flame = time % 0.25F < 0.12F
            ? 0xFFFFFF00
            : 0xFFFF5500;

        if (time < 7) {
            g.fill(rx + 9, ry + 18, rx + 15, ry + 26, flame);
        }
    }

    // 100M: galaxy godlike animation.
    private static void renderGalaxy(
        GuiGraphics g, Donation d, float time,
        int x, int y, int width
    ) {

        int cx = x + width / 2;
        int cy = y + 91;

        drawStars(g, x, y, width, time);

        // Multiple rotating galaxy rings.
        for (int ring = 0; ring < 3; ring++) {

            for (int i = 0; i < 24; i++) {

                double angle = time * (1.2 + ring * 0.5)
                    + i * Math.PI / 12;

                int radius = 12 + ring * 13;

                int px = cx + (int)(Math.cos(angle) * radius);
                int py = cy + (int)(Math.sin(angle) * radius * 0.65);

                int color = rainbow(time * 0.5F + i * 0.025F + ring * 0.2F);

                g.fill(px - 3, py - 3, px + 4, py + 4, color);
            }
        }

        g.fill(cx - 7, cy - 7, cx + 8, cy + 8, 0xFFFFFFFF);

        // Rainbow rays.
        for (int i = 0; i < 16; i++) {

            double angle = time * 1.5 + i * Math.PI / 8;

            int px = cx + (int)(Math.cos(angle) * 65);
            int py = cy + (int)(Math.sin(angle) * 35);

            g.fill(
                px - 3, py - 3,
                px + 4, py + 4,
                rainbow(time + i * 0.06F)
            );
        }
    }

    private static void drawStars(
        GuiGraphics g, int x, int y, int width, float time
    ) {

        Random random = new Random(12345);

        for (int i = 0; i < 45; i++) {

            int sx = x + random.nextInt(Math.max(1, width));
            int sy = y + 25 + random.nextInt(110);

            if ((int)(time * 5 + i) % 2 == 0) {
                g.fill(sx, sy, sx + 2, sy + 2, 0xFFFFFFFF);
            }
        }
    }

    private static void centered(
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
