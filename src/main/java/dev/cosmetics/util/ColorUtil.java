package dev.cosmetics.util;

import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ColorUtil {

    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private static final Pattern MM_HEX_PATTERN = Pattern.compile("<#([A-Fa-f0-9]{6})>");
    private static final Pattern GRADIENT_PATTERN = Pattern.compile(
            "<(?:gradient|g):((?:#[A-Fa-f0-9]{6})(?::#[A-Fa-f0-9]{6})+)(?::[-0-9.]+)?>(.*?)</(?:gradient|g)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern ANIM_GRADIENT_PATTERN = Pattern.compile(
            "<(?:anim|agradient|ag):((?:#[A-Fa-f0-9]{6})(?::#[A-Fa-f0-9]{6})+)(?::[-0-9.]+)?>(.*?)</(?:anim|agradient|ag)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern RAINBOW_PATTERN = Pattern.compile("<rainbow>(.*?)</rainbow>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private ColorUtil() {
    }

    public static String color(String text) {
        return colorAnimated(text, (System.currentTimeMillis() / 90L) % 1000L / 20.0);
    }

    public static String colorAnimated(String text, double phase) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String result = translateMiniMessageFormats(text);
        result = applyGradients(result, ANIM_GRADIENT_PATTERN, phase, true);
        result = applyGradients(result, GRADIENT_PATTERN, 0.0, false);
        result = applyRainbow(result, phase);

        Matcher mmHex = MM_HEX_PATTERN.matcher(result);
        StringBuffer mmBuf = new StringBuffer();
        while (mmHex.find()) {
            mmHex.appendReplacement(mmBuf, toSectionHex(mmHex.group(1)));
        }
        mmHex.appendTail(mmBuf);
        result = mmBuf.toString();

        Matcher matcher = HEX_PATTERN.matcher(result);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String hex = matcher.group(1);
            matcher.appendReplacement(buffer, toSectionHex(hex));
        }
        matcher.appendTail(buffer);
        return ChatColor.translateAlternateColorCodes('&', buffer.toString());
    }

    public static Color parseBukkitColor(String hex, Color fallback) {
        if (hex == null || hex.isBlank()) {
            return fallback;
        }
        String clean = hex.trim();
        if (clean.startsWith("&#")) {
            clean = clean.substring(2);
        } else if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        if (clean.length() != 6) {
            return fallback;
        }
        try {
            int rgb = Integer.parseInt(clean, 16);
            return Color.fromRGB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static Color lerpColor(Color c1, Color c2, double t) {
        double clamped = Math.max(0.0, Math.min(1.0, t));
        int r = clamp((int) Math.round(c1.getRed() + (c2.getRed() - c1.getRed()) * clamped));
        int g = clamp((int) Math.round(c1.getGreen() + (c2.getGreen() - c1.getGreen()) * clamped));
        int b = clamp((int) Math.round(c1.getBlue() + (c2.getBlue() - c1.getBlue()) * clamped));
        return Color.fromRGB(r, g, b);
    }

    public static Color hsbColor(float hue, float saturation, float brightness) {
        float h = hue - (float) Math.floor(hue);
        java.awt.Color awt = java.awt.Color.getHSBColor(h, saturation, brightness);
        return Color.fromRGB(awt.getRed(), awt.getGreen(), awt.getBlue());
    }

    private static String translateMiniMessageFormats(String input) {
        return input
                .replaceAll("(?i)<(?:bold|b)>", "&l")
                .replaceAll("(?i)</(?:bold|b)>", "&r")
                .replaceAll("(?i)<(?:italic|em|i)>", "&o")
                .replaceAll("(?i)</(?:italic|em|i)>", "&r")
                .replaceAll("(?i)<(?:underlined|u)>", "&n")
                .replaceAll("(?i)</(?:underlined|u)>", "&r")
                .replaceAll("(?i)<(?:strikethrough|st)>", "&m")
                .replaceAll("(?i)</(?:strikethrough|st)>", "&r")
                .replaceAll("(?i)<(?:obfuscated|obf)>", "&k")
                .replaceAll("(?i)</(?:obfuscated|obf)>", "&r")
                .replaceAll("(?i)<(?:reset|r)>", "&r");
    }

    private static String applyGradients(String input, Pattern pattern, double phase, boolean animated) {
        Matcher m = pattern.matcher(input);
        if (!m.find()) {
            return input;
        }
        m.reset();
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String[] hexParts = m.group(1).split(":");
            List<java.awt.Color> colors = new ArrayList<>(hexParts.length);
            for (String h : hexParts) {
                if (h.startsWith("#") && h.length() == 7) {
                    colors.add(java.awt.Color.decode(h));
                }
            }
            if (colors.size() < 2) {
                continue;
            }
            String inner = m.group(2);
            String rendered = renderMultiGradientString(inner, colors, phase, animated);
            m.appendReplacement(sb, Matcher.quoteReplacement(rendered));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String applyRainbow(String input, double phase) {
        Matcher m = RAINBOW_PATTERN.matcher(input);
        if (!m.find()) {
            return input;
        }
        m.reset();
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String inner = m.group(1);
            String rendered = renderRainbowString(inner, phase);
            m.appendReplacement(sb, Matcher.quoteReplacement(rendered));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String renderMultiGradientString(String raw, List<java.awt.Color> colors, double phase, boolean animated) {
        String formats = extractLeadingFormats(raw);
        String clean = stripFormatCodes(raw);
        if (clean.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        int len = clean.length();
        int segments = colors.size() - 1;

        for (int i = 0; i < len; i++) {
            char ch = clean.charAt(i);
            if (Character.isWhitespace(ch)) {
                out.append(ch);
                continue;
            }
            double t;
            if (animated) {
                double wave = Math.sin((i * 0.35) - phase);
                t = (wave + 1.0) * 0.5;
            } else {
                t = len <= 1 ? 0.0 : (double) i / (len - 1);
            }

            double scaled = Math.max(0.0, Math.min(1.0, t)) * segments;
            int idx = Math.min(segments - 1, (int) Math.floor(scaled));
            double localT = scaled - idx;
            java.awt.Color c1 = colors.get(idx);
            java.awt.Color c2 = colors.get(idx + 1);

            int r = (int) Math.round(c1.getRed() + (c2.getRed() - c1.getRed()) * localT);
            int g = (int) Math.round(c1.getGreen() + (c2.getGreen() - c1.getGreen()) * localT);
            int b = (int) Math.round(c1.getBlue() + (c2.getBlue() - c1.getBlue()) * localT);
            String hex = String.format("%02X%02X%02X", clamp(r), clamp(g), clamp(b));
            out.append(toSectionHex(hex)).append(formats).append(ch);
        }
        return out.toString();
    }

    private static String renderRainbowString(String raw, double phase) {
        String formats = extractLeadingFormats(raw);
        String clean = stripFormatCodes(raw);
        if (clean.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < clean.length(); i++) {
            char ch = clean.charAt(i);
            if (Character.isWhitespace(ch)) {
                out.append(ch);
                continue;
            }
            float hue = (float) (((i * 0.06) - (phase * 0.12)) % 1.0);
            if (hue < 0) hue += 1.0f;
            java.awt.Color c = java.awt.Color.getHSBColor(hue, 0.78f, 1.0f);
            String hex = String.format("%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
            out.append(toSectionHex(hex)).append(formats).append(ch);
        }
        return out.toString();
    }

    private static String extractLeadingFormats(String raw) {
        StringBuilder fmt = new StringBuilder();
        for (int i = 0; i < raw.length() - 1; i++) {
            char c = raw.charAt(i);
            char next = Character.toLowerCase(raw.charAt(i + 1));
            if ((c == '&' || c == '§') && "klmno".indexOf(next) >= 0) {
                fmt.append('§').append(next);
            }
        }
        return fmt.toString();
    }

    private static String stripFormatCodes(String raw) {
        return raw.replaceAll("[&§][0-9a-fk-orA-FK-OR]", "");
    }

    private static String toSectionHex(String hex6) {
        StringBuilder sb = new StringBuilder("§x");
        for (char c : hex6.toCharArray()) {
            sb.append('§').append(c);
        }
        return sb.toString();
    }

    private static int clamp(int val) {
        return Math.max(0, Math.min(255, val));
    }

    public static List<String> color(List<String> lines) {
        List<String> result = new ArrayList<>(lines.size());
        for (String line : lines) {
            result.add(color(line));
        }
        return result;
    }

    public static void send(CommandSender sender, String prefix, String message) {
        sender.sendMessage(color(prefix + message));
    }

    public static void sendActionBar(org.bukkit.entity.Player player, String message) {
        if (player == null || message == null || message.isEmpty()) return;
        player.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                net.md_5.bungee.api.chat.TextComponent.fromLegacyText(color(message)));
    }

    public static String formatWithSpaces(long amount) {
        return String.format("%,d", amount).replace(',', ' ').replace('\u00A0', ' ');
    }

    public static String formatCompact(long amount) {
        if (amount >= 1_000_000_000L) {
            return String.format("%.1fB", amount / 1_000_000_000.0).replace(',', '.');
        }
        if (amount >= 1_000_000L) {
            return String.format("%.1fM", amount / 1_000_000.0).replace(',', '.');
        }
        if (amount >= 1_000L) {
            return String.format("%.1fK", amount / 1_000.0).replace(',', '.');
        }
        return String.valueOf(amount);
    }
}
