package net.lenni0451.rivet.backend.awt.text;

import lombok.Getter;
import lombok.experimental.Accessors;
import net.lenni0451.commons.color.Color;
import net.lenni0451.rivet.backend.text.Font;
import net.lenni0451.rivet.backend.text.ShapedText;
import net.lenni0451.rivet.backend.text.TextDecorations;
import net.lenni0451.rivet.math.Rectangle;
import net.lenni0451.rivet.text.model.TextFormat;
import net.lenni0451.rivet.text.model.TextLine;
import net.lenni0451.rivet.text.model.TextSection;

import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

@Getter
@Accessors(fluent = true, chain = true, makeFinal = true)
public class AWTFont implements Font {

    public static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);

    public static AWTFont defaultFont() {
        return new AWTFont(new java.awt.Font(null));
    }


    private final java.awt.Font font;
    private final List<java.awt.Font> fonts;
    private final LineMetrics lineMetrics;

    public AWTFont(final java.awt.Font font) {
        this(List.of(font));
    }

    public AWTFont(final List<java.awt.Font> fonts) {
        if (fonts.isEmpty()) throw new IllegalArgumentException("Fonts list must not be empty");
        this.fonts = List.copyOf(fonts);
        this.font = this.fonts.get(0);
        this.lineMetrics = this.font.getLineMetrics("", CONTEXT);
    }

    @Override
    public int size() {
        return this.font.getSize();
    }

    @Override
    public float height() {
        return this.lineMetrics.getHeight();
    }

    @Override
    public Font derive(final int size) {
        List<java.awt.Font> derivedFonts = new ArrayList<>();
        for (java.awt.Font font : this.fonts) {
            derivedFonts.add(font.deriveFont((float) size));
        }
        return new AWTFont(derivedFonts);
    }

    @Override
    public ShapedText shapeText(final String text, final Color color) {
        return this.shapeText(new TextLine(new TextSection(text, TextFormat.DEFAULT.withColor(color))));
    }

    @Override
    public ShapedText shapeText(final TextLine line) {
        TextDecorations.VisualBounds visualBounds = new TextDecorations.VisualBounds();
        float minLogicalY = -this.lineMetrics.getAscent();
        float maxLogicalY = this.lineMetrics.getDescent() + this.lineMetrics.getLeading();

        float currentX = 0;
        List<AWTShapedText.Section> shapedSections = new ArrayList<>();

        for (TextSection section : line.sections()) {
            TextFormat format = section.format();
            int style = java.awt.Font.PLAIN;
            if (format.bold()) style |= java.awt.Font.BOLD;
            if (format.italic()) style |= java.awt.Font.ITALIC;

            List<FontRun> runs = this.splitIntoRuns(section.text(), style);
            for (FontRun run : runs) {
                java.awt.Font sectionFont = run.font();
                String runText = run.text();

                GlyphVector glyphVector = sectionFont.createGlyphVector(CONTEXT, runText);
                LineMetrics sectionLineMetrics = sectionFont.getLineMetrics(runText.isEmpty() ? " " : runText, CONTEXT);
                float advance = (float) glyphVector.getLogicalBounds().getWidth();

                float fontSize = sectionFont.getSize();
                float outlineWidth = TextDecorations.outlineWidth(format, fontSize);

                Shape outlineShape = null;
                Stroke outlineStroke = null;
                if (glyphVector.getNumGlyphs() > 0) {
                    if (outlineWidth > 0) {
                        outlineShape = glyphVector.getOutline();
                        outlineStroke = new BasicStroke(outlineWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
                    }

                    Rectangle2D glyphBounds = glyphVector.getVisualBounds();
                    if (glyphBounds.getWidth() > 0 && glyphBounds.getHeight() > 0) {
                        visualBounds.addGlyphs(
                                currentX + (float) glyphBounds.getX(), (float) glyphBounds.getY(),
                                currentX + (float) (glyphBounds.getX() + glyphBounds.getWidth()), (float) (glyphBounds.getY() + glyphBounds.getHeight()),
                                format, fontSize
                        );
                    }
                }
                if (advance > 0) {
                    if (format.underlined()) {
                        float thickness = TextDecorations.lineThickness(sectionLineMetrics.getUnderlineThickness(), format);
                        visualBounds.addLine(currentX, advance, sectionLineMetrics.getUnderlineOffset(), thickness, format, fontSize);
                    }
                    if (format.strikethrough()) {
                        float thickness = TextDecorations.lineThickness(sectionLineMetrics.getStrikethroughThickness(), format);
                        visualBounds.addLine(currentX, advance, sectionLineMetrics.getStrikethroughOffset(), thickness, format, fontSize);
                    }
                }

                minLogicalY = Math.min(minLogicalY, -sectionLineMetrics.getAscent());
                maxLogicalY = Math.max(maxLogicalY, sectionLineMetrics.getDescent() + sectionLineMetrics.getLeading());
                shapedSections.add(new AWTShapedText.Section(
                        sectionFont,
                        format,
                        glyphVector,
                        sectionLineMetrics,
                        outlineShape,
                        outlineStroke,
                        currentX,
                        advance
                ));
                currentX += advance;
            }
        }

        return new AWTShapedText(shapedSections, visualBounds.build(), new Rectangle(0, minLogicalY, currentX, maxLogicalY - minLogicalY));
    }

    private List<FontRun> splitIntoRuns(final String text, final int style) {
        if (this.fonts.size() <= 1 || text.isEmpty()) {
            return List.of(new FontRun(this.withStyle(this.font, style), text));
        }

        List<FontRun> runs = new ArrayList<>();
        int length = text.length();
        int i = 0;
        while (i < length) {
            int codePoint = text.codePointAt(i);
            int charCount = Character.charCount(codePoint);
            java.awt.Font matchingFont = this.findFont(codePoint);
            int runStart = i;
            i += charCount;
            while (i < length) {
                int nextCodePoint = text.codePointAt(i);
                if (this.findFont(nextCodePoint) != matchingFont) break;
                i += Character.charCount(nextCodePoint);
            }
            runs.add(new FontRun(this.withStyle(matchingFont, style), text.substring(runStart, i)));
        }
        return runs;
    }

    private java.awt.Font findFont(final int codePoint) {
        for (java.awt.Font f : this.fonts) {
            if (f.canDisplay(codePoint)) return f;
        }
        return this.font;
    }

    private java.awt.Font withStyle(final java.awt.Font font, final int style) {
        if (style == font.getStyle()) return font;
        return font.deriveFont(style);
    }


    private record FontRun(java.awt.Font font, String text) {
    }

}
