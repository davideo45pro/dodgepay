
package net.dodgepay;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;

import com.mojang.brigadier.arguments.StringArgumentType;

import java.util.*;
import java.util.regex.*;

public class DodgePay implements ClientModInitializer {

    private static final Pattern PAY_PATTERN = Pattern.compile(
        "^\\s*YOU RECEIVED\\s+\\$?(?<amount>[\\d,]+(?:\\.\\d+)?\\s*[KMB]?)\\s+FROM\\s+(?<name>[A-Za-z0-9_]{3,16})\\.?\\s*$",
        Pattern.CASE_INSENSITIVE
    );

    private static final List<ActivePay> active = new ArrayList<>();

    private static final class ActivePay {
        String name;
        String amount;
        int tier;
        long start;

        ActivePay(String name, String amount, int tier) {
            this.name = name;
            this.amount = amount;
            this.tier = tier;
            this.start = System.currentTimeMillis();
        }
    }

    @Override
    public void onInitializeClient() {

        // Detect normal chat AND actionbar/system messages.
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            handle(message.getString().trim());
        });

        // Test command: /dptest 100k
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
            dispatcher.register(
                ClientCommandManager.literal("dptest")
                    .then(ClientCommandManager.argument(
                        "amount", StringArgumentType.word()
                    ).executes(context -> {
                        addPay(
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

    private void handle(String message) {
        Matcher matcher = PAY_PATTERN.matcher(message);

        if (matcher.matches()) {
            addPay(
                matcher.group("name"),
                matcher.group("amount")
            );
        }
    }

    private void addPay(String name, String rawAmount) {

        String amount = rawAmount.toUpperCase()
            .replace(",", "")
            .replace(" ", "");

        double multiplier = 1;

        if (amount.endsWith("K")) {
            multiplier = 1_000;
            amount = amount.substring(0, amount.length() - 1);
        } else if (amount.endsWith("M")) {
            multiplier = 1_000_000;
            amount = amount.substring(0, amount.length() - 1);
        } else if (amount.endsWith("B")) {
            multiplier = 1_000_000_000;
            amount = amount.substring(0, amount.length() - 1);
        }

        double value;

        try {
            value = Double.parseDouble(amount) * multiplier;
        } catch (NumberFormatException exception) {
            return;
        }

        if (value < 10_000) return;

        int tier =
            value >= 100_000_000 ? 5 :
            value >= 10_000_000 ? 4 :
            value >= 1_000_000 ? 3 :
            value >= 100_000 ? 2 : 1;

        // Every donation gets its OWN animation.
        active.add(new ActivePay(name, rawAmount, tier));
    }

    private void render(GuiGraphics g) {

        long now = System.currentTimeMillis();

        // Remove expired animations without blocking other donations.
        active.removeIf(pay ->
            now - pay.start > (pay.tier == 1 ? 6000 : 10000)
        );

        int w = g.guiWidth();
        int h = g.guiHeight();

        int bigIndex = 0;
        int smallIndex = 0;

        for (ActivePay pay : active) {

            float time = (now - pay.start) / 1000f;

            if (pay.tier == 1) {
                renderSmall(g, pay, time, w, smallIndex++);
            } else {
                renderBig(g, pay, time, w, h, bigIndex++);
            }
        }
    }

    // 10K: small sliding notification.
    private void renderSmall(
        GuiGraphics g, ActivePay pay,
        float time, int w, int index
    ) {
        var font = Minecraft.getInstance().font;

        String line = pay.name + "  +" + pay.amount;

        int width = font.width(line) + 24;
        int x = w - width - 12;
        int y = 12 + index * 29;

        float alpha = Math.min(1f, Math.min(time * 4f, (6f - time) * 2f));
        int background = ((int)(alpha * 220) << 24) | 0x00101010;

        g.fill(x, y, x + width, y + 23, background);
        g.fill(x, y, x + 4, y + 23, 0xFF55FF55);

        g.drawString(font, line, x + 10, y + 7, 0xFFFFFFFF);
    }

    private void renderBig(
        GuiGraphics g, ActivePay pay,
        float time, int w, int h, int index
    ) {

        int cardWidth = Math.min(390, w - 24);
        int x = (w - cardWidth) / 2;

        int y = h / 2 - 62 + index * 105;
        y = Math.min(y, h - 105);

        g.fill(x, y, x + cardWidth, y + 94, 0xDD101020);
        g.fill(x, y, x + cardWidth, y + 3, 0xFFFFD700);

        String name = pay.name;
        String amount = pay.amount;

        switch (pay.tier) {

            case 2 -> renderRoulette(
                g, name, amount, time, x, y, cardWidth
            );

            case 3 -> renderRocket(
                g, name, amount, time, x, y, cardWidth
            );

            case 4 -> renderMoon(
                g, name, amount, time, x, y, cardWidth
            );

            case 5 -> renderGalaxy(
                g, name, amount, time, x, y, cardWidth
            );
        }
    }

    // 100K: JACKPOT ROULETTE.
    private void renderRoulette(
        GuiGraphics g, String name, String amount,
        float time, int x, int y, int width
    ) {

        drawCentered(g, "JACKPOT ROULETTE!", x + width / 2, y + 10, 0xFFFFD700);

        int cx = x + width / 2;
        int cy = y + 52;

        float spin = time < 5
            ? time * 8f
            : 40f + Math.min(time - 5, 2f) * 1.5f;

        int[] colors = {
            0xFFFF3333, 0xFF33FF66, 0xFF3399FF,
            0xFFFFDD00, 0xFFCC33FF, 0xFFFFFFFF
        };

        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {

                if (dx * dx + dy * dy > 16) continue;

                double angle = Math.atan2(dy, dx);
                int sector = Math.floorMod(
                    (int)((angle + Math.PI) * 6 / (Math.PI * 2) + spin),
                    colors.length
                );

                g.fill(
                    cx + dx * 5, cy + dy * 5,
                    cx + dx * 5 + 5, cy + dy * 5 + 5,
                    colors[sector]
                );
            }
        }

        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFFFFFFFF);

        drawCentered(
            g,
            time > 5 ? "★ JACKPOT! ★" : "SPINNING...",
            cx, y + 78,
            time > 5 ? 0xFFFFD700 : 0xFFFFFFFF
        );

        drawCentered(
            g, name + " donated " + amount,
            cx, y + 90, 0xFFFFFFFF
        );
    }

    // 1M: spaceship flying toward the moon.
    private void renderRocket(
        GuiGraphics g, String name, String amount,
        float time, int x, int y, int width
    ) {

        drawCentered(g, "SPACE JOURNEY!", x + width / 2, y + 10, 0xFF55DDFF);

        int progress = (int)Math.min(1f, time / 8f * 0.8f);
        int rocketX = x + 35 + (int)(progress * (width - 100));
        int rocketY = y + 47 - (int)(Math.sin(time * 3) * 5);

        drawStars(g, x, y, width, time);

        // Rocket body.
        g.fill(rocketX, rocketY, rocketX + 27, rocketY + 13, 0xFFFFFFFF);
        g.fill(rocketX + 7, rocketY - 5, rocketX + 20, rocketY + 18, 0xFFDDDDDD);
        g.fill(rocketX + 10, rocketY - 2, rocketX + 17, rocketY + 5, 0xFF33CCFF);

        // Wings.
        g.fill(rocketX, rocketY + 8, rocketX + 6, rocketY + 19, 0xFFFF4444);
        g.fill(rocketX + 21, rocketY + 8, rocketX + 27, rocketY + 19, 0xFFFF4444);

        // Flames.
        int flame = time % 0.3f < 0.15f ? 0xFFFFDD00 : 0xFFFF5500;
        g.fill(rocketX + 9, rocketY + 18, rocketX + 18, rocketY + 26, flame);

        drawCentered(g, name + " donated " + amount,
            x + width / 2, y + 78, 0xFFFFFFFF);
    }

    // 10M: moon landing.
    private void renderMoon(
        GuiGraphics g, String name, String amount,
        float time, int x, int y, int width
    ) {

        drawCentered(g, "MOON LANDING!", x + width / 2, y + 10, 0xFFFFDD55);

        drawStars(g, x, y, width, time);

        int moonX = x + width / 2 + 55;
        int moonY = y + 48;

        g.fill(moonX - 18, moonY - 13, moonX + 18, moonY + 13, 0xFFBBBBBB);
        g.fill(moonX - 12, moonY - 18, moonX + 12, moonY - 13, 0xFFEEEEEE);
        g.fill(moonX - 10, moonY + 13, moonX + 10, moonY + 18, 0xFF888888);

        int rocketX = x + 25 + (int)(Math.min(1f, time / 6f) * (width / 2 - 5));
        int rocketY = y + 30 + (int)(Math.min(1f, time / 6f) * 23);

        g.fill(rocketX, rocketY, rocketX + 22, rocketY + 11, 0xFFFFFFFF);
        g.fill(rocketX + 7, rocketY - 5, rocketX + 16, rocketY + 16, 0xFFDDDDDD);
        g.fill(rocketX + 9, rocketY + 16, rocketX + 14, rocketY + 22,
            time % 0.3f < 0.15f ? 0xFFFFFF00 : 0xFFFF5500);

        drawCentered(g, name + " reached the MOON! " + amount,
            x + width / 2, y + 78, 0xFFFFFFFF);
    }

    // 100M: GALAXY GODLIKE.
    private void renderGalaxy(
        GuiGraphics g, String name, String amount,
        float time, int x, int y, int width
    ) {

        int rainbow = rainbow(time * 0.6f);

        drawCentered(
            g, "★ GALAXY GODLIKE ★",
            x + width / 2, y + 10, rainbow
        );

        drawStars(g, x, y, width, time);

        int cx = x + width / 2;
        int cy = y + 52;

        for (int i = 0; i < 12; i++) {
            double angle = time * 2 + i * Math.PI / 6;
            int radius = 15 + (i % 3) * 5;

            int px = cx + (int)(Math.cos(angle) * radius);
            int py = cy + (int)(Math.sin(angle) * radius);

            int color = rainbow(time + i * 0.08f);

            g.fill(px - 3, py - 3, px + 4, py + 4, color);
        }

        g.fill(cx - 5, cy - 5, cx + 6, cy + 6, 0xFFFFFFFF);

        drawCentered(
            g, name + " donated " + amount,
            cx, y + 78, 0xFFFFFFFF
        );
    }

    private void drawStars(
        GuiGraphics g, int x, int y,
        int width, float time
    ) {

        Random random = new Random(1234);

        for (int i = 0; i < 25; i++) {
            int sx = x + random.nextInt(width);
            int sy = y + 25 + random.nextInt(45);

            if ((int)(time * 5 + i) % 2 == 0) {
                g.fill(sx, sy, sx + 2, sy + 2, 0xFFFFFFFF);
            }
        }
    }

    private void drawCentered(
        GuiGraphics g, String text,
        int centerX, int y, int color
    ) {

        var font = Minecraft.getInstance().font;
        g.drawString(
            font,
            text,
            centerX - font.width(text) / 2,
            y,
            color
        );
    }

    private static int rainbow(float hue) {
        return 0xFF000000 |
            java.awt.Color.HSBtoRGB(hue % 1f, 0.85f, 1f);
    }
}
