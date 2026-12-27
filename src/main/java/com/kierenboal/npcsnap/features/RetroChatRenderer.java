package com.kierenboal.npcsnap.features;

import java.awt.*;
import java.util.*;
import lombok.*;

import static java.lang.Math.*;
import static com.kierenboal.npcsnap.features.RetroChatRenderer.Motion.*;
import static com.kierenboal.npcsnap.features.RetroChatRenderer.ColorMode.*;
import static java.awt.Color.*;

final class RetroChatRenderer {
    private static final long RANDOM_BUCKET_MILLIS = 200L;
    private static final int EFFECT_MARGIN = 8;
    private static final Map<String, ColorMode> COLOR_MODES = Map.of(
        "flash1", FLASH1, "flash2", FLASH2, "flash3", FLASH3,
        "glow1", GLOW1, "glow2", GLOW2, "glow3", GLOW3);
    private static final Map<String, Color> SOLID_COLORS = Map.of(
        "red", RED, "green", GREEN, "cyan", CYAN,
        "purple", new Color(0x800080), "white", WHITE, "yellow", YELLOW);
    private static final Map<String, Motion> MOTIONS = Map.of(
        "wave", WAVE, "wave2", WAVE2, "shake", SHAKE,
        "slide", SLIDE, "scroll", SCROLL);
    private static final Map<String, Color> RETRO_COLORS = retroColors();
    private static final Color[] FLASH_GREEN = {new Color(0x80FF80), new Color(0x008000)};
    private static final Color[] GLOW_WARM = {RED, ORANGE, YELLOW, GREEN, CYAN};
    private static final Color[] GLOW_DARK = {RED, MAGENTA, BLUE, new Color(0x800000)};
    private static final Color[] GLOW_LIGHT = {WHITE, GREEN, WHITE, CYAN};
    private static final Color[] RANDOM_COLORS = RETRO_COLORS.values().toArray(new Color[0]);

    static ParsedChat plain(String text){
        return new ParsedChat(text, YELLOW, SOLID, NONE, null, text.length());
    }

    static ParsedChat parse(String source){
        String text = source == null ? "" : source.replace("<at>", "@");
        Color color = YELLOW;
        ColorMode colorMode = SOLID;
        Motion motion = NONE;
        boolean colorFound = false;

        for(int pass=0; pass<2; pass++){
            boolean retro = isRetroTag(text, 0);
            int end = retro ? 4 : text.indexOf(':');
            if(end <= 0 || end > 7) break;
            String code = text.substring(retro ? 1 : 0, end).toLowerCase(Locale.ROOT);
            Color namedColor = retro ? RETRO_COLORS.get(code) : SOLID_COLORS.get(code);
            var mode = retro ? ("ran".equals(code) ? RANDOM : null) : COLOR_MODES.get(code);
            var animation = retro ? null : MOTIONS.get(code);
            if(!colorFound && (namedColor != null || mode != null)){
                colorFound = true;
                colorMode = mode == null ? SOLID : mode;
                color = namedColor == null ? YELLOW : namedColor;
            } else if(motion == NONE && animation != null){
                motion = animation;
            } else break;
            text = text.substring(end+1);
        }

        StringBuilder visible = null;
        Color[] inlineColors = null;
        int inlineStart = text.length();
        Color currentColor = null;
        for(int index=0; index < text.length();){
            if(isRetroTag(text, index)){
                String code = text.substring(index+1, index+4).toLowerCase(Locale.ROOT);
                Color inline = RETRO_COLORS.get(code);
                if(inline != null || "ran".equals(code)){
                    if(visible == null){
                        inlineStart = index;
                        visible = new StringBuilder(text.length()).append(text, 0, index);
                        inlineColors = new Color[text.length() - index-5];
                    }
                    currentColor = inline;
                    index += 5;
                    continue;
                }
            }
            if(visible != null){
                inlineColors[visible.length() - inlineStart] = currentColor;
                visible.append(text.charAt(index));
            }
            index++;
        }
        return new ParsedChat(visible == null ? text : visible.toString(), color, colorMode, motion, inlineColors, inlineStart);
    }

    private static boolean isRetroTag(String text, int index){
        return index+4 < text.length() && text.charAt(index) == '@' && text.charAt(index+4) == '@';
    }

    Rectangle bounds(ParsedChat chat, FontMetrics metrics, int centerX, int cursorY){
        int width = metrics.stringWidth(chat.text);
        int margin = chat.motion == NONE ? 0 : EFFECT_MARGIN;
        return new Rectangle(centerX - width/2 - margin, cursorY - metrics.getHeight() - margin,
            max(1, width + margin*2), metrics.getHeight() + margin*2);
    }

    void draw(Graphics2D graphics, ParsedChat chat, Rectangle bounds, Object actor, long now, Color shadow){
        var metrics = graphics.getFontMetrics();
        int textWidth = metrics.stringWidth(chat.text);
        int margin = chat.motion == NONE ? 0 : EFFECT_MARGIN;
        int startX = bounds.x + margin + max(0, (bounds.width - margin*2 - textWidth) / 2);
        int baseline = bounds.y + margin + metrics.getAscent();
        Shape oldClip = graphics.getClip();
        graphics.clip(bounds);
        long phase = floorMod(now, 4000L);
        int x = startX + wholeTextX(chat.motion, phase, bounds.width, textWidth);
        for(int i=0; i < chat.text.length(); i++){
            String character = chat.text.substring(i, i+1);
            int y = baseline + characterY(chat.motion, phase, i);
            int charX = x + characterX(chat.motion, phase, i);
            Color color = color(chat, actor, now, i);
            graphics.setColor(shadow);
            graphics.drawString(character, charX+1, y+1);
            graphics.setColor(color);
            graphics.drawString(character, charX, y);
            x += metrics.stringWidth(character);
        }
        graphics.setClip(oldClip);
    }

    static Color color(ParsedChat chat, Object actor, long now, int characterIndex){
        long phase = floorMod(now, 4000L);
        boolean inline = characterIndex >= chat.inlineStart && characterIndex < chat.text.length();
        Color override = inline ? chat.inlineColors[characterIndex - chat.inlineStart] : null;
        if(override != null) return override;
        switch(inline ? RANDOM : chat.colorMode){
            case RANDOM:
                long bucket = floorDiv(now, RANDOM_BUCKET_MILLIS);
                int seed = System.identityHashCode(actor) * 31 + chat.text.hashCode() + characterIndex*131;
                return RANDOM_COLORS[floorMod(mix(seed, bucket), RANDOM_COLORS.length)];
            case FLASH1: return phase/250L % 2 == 0 ? RED : YELLOW;
            case FLASH2: return phase/250L % 2 == 0 ? CYAN : BLUE;
            case FLASH3: return FLASH_GREEN[(int)(phase/250L % 2)];
            case GLOW1: return cycle(phase, characterIndex, GLOW_WARM);
            case GLOW2: return cycle(phase, characterIndex, GLOW_DARK);
            case GLOW3: return cycle(phase, characterIndex, GLOW_LIGHT);
            default: return chat.color;
        }
    }

    private static int mix(int seed, long bucket){
        long value = bucket ^ seed;
        value ^= value >>> 33;
        value *= 0xff51afd7ed558ccdl;
        value ^= value >>> 33;
        return (int)value;
    }

    private static Color cycle(long phase, int characterIndex, Color[] colors){
        return colors[floorMod((int)(phase/200L) + characterIndex/2, colors.length)];
    }

    private static int characterY(Motion motion, long phase, int index){
        if(motion == WAVE || motion == WAVE2)
            return (int)round(sin(phase/180.0 + index*(motion == WAVE ? 0.7 : 0.45)) * 5.0);
        if(motion == SHAKE) return floorMod(mix(index, phase/80L), 7) - 3;
        if(motion == SLIDE) return (int)round(-7.0*cos(phase*PI/2000.0));
        return 0;
    }

    private static int characterX(Motion motion, long phase, int index){
        if(motion == WAVE2) return (int)round(sin(phase/210.0 + index*0.55) * 3.0);
        if(motion == SHAKE) return floorMod(mix(index+17, phase/80L), 5) - 2;
        return 0;
    }

    private static int wholeTextX(Motion motion, long phase, int boundsWidth, int textWidth){
        if(motion != SCROLL) return 0;
        int distance = boundsWidth + textWidth;
        return boundsWidth - (int)(distance*phase/4000L);
    }

    private static Map<String, Color> retroColors(){
        Map<String, Color> colors = new LinkedHashMap<>();
        colors.put("red", new Color(0xFF0000)); colors.put("dre", new Color(0x800000));
        colors.put("lre", new Color(0xFF6060)); colors.put("ora", new Color(0xFF9040));
        colors.put("or1", new Color(0xFF7F00)); colors.put("or2", new Color(0xC06000));
        colors.put("or3", new Color(0xFF4000)); colors.put("yel", new Color(0xFFFF00));
        colors.put("gr1", new Color(0xC0FF00)); colors.put("gre", new Color(0x00C000));
        colors.put("gr2", new Color(0x40FF40)); colors.put("gr3", new Color(0x80FF00));
        colors.put("blu", new Color(0x0000FF)); colors.put("cya", new Color(0x00FFFF));
        colors.put("mag", new Color(0xFF00FF)); colors.put("bla", BLACK);
        colors.put("whi", WHITE);
        return Collections.unmodifiableMap(colors);
    }

    @RequiredArgsConstructor(access=AccessLevel.PRIVATE)
    static final class ParsedChat {
        final String text;
        final Color color;
        final ColorMode colorMode;
        final Motion motion;
        // Inline tags override the leading style. A null entry selects the random palette.
        final Color[] inlineColors;
        final int inlineStart;
    }

    enum ColorMode { SOLID, RANDOM, FLASH1, FLASH2, FLASH3, GLOW1, GLOW2, GLOW3 }
    enum Motion { NONE, WAVE, WAVE2, SHAKE, SLIDE, SCROLL }
}
