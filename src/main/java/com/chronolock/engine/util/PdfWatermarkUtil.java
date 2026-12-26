package com.chronolock.engine.util;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.util.Matrix;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class PdfWatermarkUtil {

    // 150 DPI gives crisp printable exam text without blowing up RAM or download size
    private static final float FLATTEN_DPI = 150f;
    private static final float JPEG_QUALITY = 0.85f;
    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static byte[] applyForensicWatermarkAndFlatten(byte[] pdfBytes, String paperCode, String centerId)
            throws IOException {

        String timestamp = LocalDateTime.now().format(TS_FORMAT);
        String watermarkText = String.format("CHRONOLOCK | %s | CENTER: %s | %s", paperCode, centerId, timestamp);

        try (PDDocument stampedDoc = Loader.loadPDF(pdfBytes);
             PDDocument flattenedDoc = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

            // Step 1: Stamp diagonal semi-transparent watermark onto every page in RAM
            for (PDPage page : stampedDoc.getPages()) {
                PDRectangle mediaBox = page.getMediaBox();
                float centerX = mediaBox.getWidth() / 2f;
                float centerY = mediaBox.getHeight() / 2f;

                try (PDPageContentStream cs = new PDPageContentStream(
                        stampedDoc, page, PDPageContentStream.AppendMode.APPEND, true, true)) {

                    PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
                    gs.setNonStrokingAlphaConstant(0.28f); // Visible but never blocks exam text
                    cs.setGraphicsStateParameters(gs);

                    cs.setNonStrokingColor(new Color(180, 0, 0)); // Dark crimson forensic tint
                    cs.beginText();
                    cs.setFont(font, 22);
                    // Rotate 45 degrees centered on the page
                    cs.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(45), centerX - 210, centerY - 120));
                    cs.showText(watermarkText);
                    cs.endText();
                }
            }

            // Step 2: Rasterize each stamped page into a flat image in RAM and rebuild a fresh PDF
            PDFRenderer renderer = new PDFRenderer(stampedDoc);
            for (int i = 0; i < stampedDoc.getNumberOfPages(); i++) {
                PDRectangle originalBox = stampedDoc.getPage(i).getMediaBox();

                // Render page pixels in RAM
                BufferedImage pageImage = renderer.renderImageWithDPI(i, FLATTEN_DPI, ImageType.RGB);

                // Create a new page matching the original physical dimensions (A4/Letter/etc.)
                PDPage flatPage = new PDPage(originalBox);
                flattenedDoc.addPage(flatPage);

                PDImageXObject pdImage = JPEGFactory.createFromImage(flattenedDoc, pageImage, JPEG_QUALITY);
                try (PDPageContentStream flatCs = new PDPageContentStream(flattenedDoc, flatPage)) {
                    flatCs.drawImage(pdImage, 0, 0, originalBox.getWidth(), originalBox.getHeight());
                }

                // Help GC reclaim image memory immediately between pages
                pageImage.flush();
            }

            flattenedDoc.save(out);
            return out.toByteArray();
        }
    }
}