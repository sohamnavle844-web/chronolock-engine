package com.chronolock.engine.util;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.util.Matrix;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class PdfWatermarkUtil {

    private static final DateTimeFormatter STAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final double DIAGONAL_ANGLE = Math.toRadians(35);

    private PdfWatermarkUtil() {
    }

    public static byte[] applyWatermark(byte[] pdfBytes, String paperCode, String centerId)
            throws IOException {

        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new IllegalArgumentException("PDF bytes must not be empty.");
        }

        String safePaper = sanitize(paperCode, "UNKNOWN");
        String safeCenter = sanitize(centerId, "UNASSIGNED");
        String timestamp = LocalDateTime.now().format(STAMP_FORMAT);

        String diagonalText = String.format(
                "CONFIDENTIAL | %s | %s | %s", safePaper, safeCenter, timestamp);
        String footerText = String.format(
                "CHRONOLOCK FORENSIC COPY | PAPER: %s | CENTER: %s | ISSUED: %s",
                safePaper, safeCenter, timestamp);

        try (PDDocument document = Loader.loadPDF(pdfBytes);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            PDType1Font boldFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font regularFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            PDExtendedGraphicsState diagonalAlpha = new PDExtendedGraphicsState();
            diagonalAlpha.setNonStrokingAlphaConstant(0.20f);

            PDExtendedGraphicsState footerAlpha = new PDExtendedGraphicsState();
            footerAlpha.setNonStrokingAlphaConstant(0.70f);

            for (PDPage page : document.getPages()) {
                PDRectangle box = page.getMediaBox();
                float startX = box.getLowerLeftX();
                float startY = box.getLowerLeftY();
                float width = box.getWidth();
                float height = box.getHeight();
                float centerX = startX + width / 2f;

                float maxDiagonalWidth = Math.min(
                        width / (float) Math.cos(DIAGONAL_ANGLE),
                        (float) Math.hypot(width, height)) * 0.78f;
                float diagonalSize = fitFontSize(boldFont, diagonalText, 20f, maxDiagonalWidth);

                float footerSize = fitFontSize(regularFont, footerText, 8f, width - 36f);

                try (PDPageContentStream cs = new PDPageContentStream(
                        document, page, PDPageContentStream.AppendMode.APPEND, true, true)) {

                    // 3 translucent diagonal rows so leaks can't be cropped out
                    cs.saveGraphicsState();
                    cs.setGraphicsStateParameters(diagonalAlpha);
                    cs.setNonStrokingColor(new Color(90, 90, 90));
                    cs.setFont(boldFont, diagonalSize);

                    float textWidth = (boldFont.getStringWidth(diagonalText) / 1000f) * diagonalSize;
                    float cos = (float) Math.cos(DIAGONAL_ANGLE);
                    float sin = (float) Math.sin(DIAGONAL_ANGLE);

                    for (float ratio : new float[]{0.25f, 0.50f, 0.75f}) {
                        float centerY = startY + height * ratio;
                        float tx = centerX - (textWidth / 2f) * cos + (diagonalSize * 0.35f) * sin;
                        float ty = centerY - (textWidth / 2f) * sin - (diagonalSize * 0.35f) * cos;

                        cs.beginText();
                        cs.setTextMatrix(Matrix.getRotateInstance(DIAGONAL_ANGLE, tx, ty));
                        cs.showText(diagonalText);
                        cs.endText();
                    }
                    cs.restoreGraphicsState();

                    // Forensic footer on every page
                    cs.saveGraphicsState();
                    cs.setGraphicsStateParameters(footerAlpha);
                    cs.setNonStrokingColor(new Color(70, 70, 70));
                    cs.setFont(regularFont, footerSize);

                    float footerWidth = (regularFont.getStringWidth(footerText) / 1000f) * footerSize;
                    float footerX = centerX - (footerWidth / 2f);
                    float footerY = startY + 16f;

                    cs.beginText();
                    cs.newLineAtOffset(footerX, footerY);
                    cs.showText(footerText);
                    cs.endText();
                    cs.restoreGraphicsState();
                }
            }

            document.save(out);
            return out.toByteArray();
        }
    }

    private static float fitFontSize(
            PDType1Font font, String text, float preferredSize, float maxWidth)
            throws IOException {
        float measured = (font.getStringWidth(text) / 1000f) * preferredSize;
        if (measured <= maxWidth || measured <= 0f) {
            return preferredSize;
        }
        return Math.max(5f, preferredSize * (maxWidth / measured));
    }

    private static String sanitize(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        // Standard 14 Helvetica only supports WinAnsi; strip non-ASCII to avoid runtime errors
        String cleaned = raw.trim().replaceAll("[^\\x20-\\x7E]", "").trim();
        return cleaned.isEmpty() ? fallback : cleaned;
    }
}