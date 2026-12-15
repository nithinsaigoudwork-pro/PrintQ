package com.printq.service;

import com.printq.exception.ApiException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

@Service
public class PrintComposerService {

    private static final float MM_TO_PT = 72f / 25.4f;

    public int extractPdfPageCount(byte[] pdfBytes) {
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            int pages = doc.getNumberOfPages();
            if (pages < 1) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PDF", "PDF has no pages");
            }
            return pages;
        } catch (ApiException e) {
            throw e;
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CORRUPT_PDF", "Unable to read PDF file");
        }
    }

    /**
     * Composes front and back Aadhaar/ID images (or first page of PDF) onto a single A4 page.
     */
    public byte[] composeAadhaar2Up(byte[] frontBytes, String frontMime, byte[] backBytes, String backMime) {
        try (PDDocument outDoc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            outDoc.addPage(page);

            BufferedImage frontImg = toBufferedImage(frontBytes, frontMime);
            BufferedImage backImg = toBufferedImage(backBytes, backMime);

            PDImageXObject frontPd = LosslessFactory.createFromImage(outDoc, frontImg);
            PDImageXObject backPd = LosslessFactory.createFromImage(outDoc, backImg);

            float pageW = page.getMediaBox().getWidth();
            float pageH = page.getMediaBox().getHeight();
            float margin = 36f; // 0.5 inch
            float maxW = pageW - (2 * margin);
            float halfH = (pageH - (3 * margin)) / 2f;

            try (PDPageContentStream cs = new PDPageContentStream(outDoc, page)) {
                drawFitCentered(cs, frontPd, margin, margin * 2 + halfH, maxW, halfH);
                drawFitCentered(cs, backPd, margin, margin, maxW, halfH);

                // Subtle center divider line
                cs.setStrokingColor(200 / 255f, 200 / 255f, 200 / 255f);
                cs.setLineWidth(0.5f);
                float midY = pageH / 2f;
                cs.moveTo(margin, midY);
                cs.lineTo(pageW - margin, midY);
                cs.stroke();
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            outDoc.save(baos);
            return baos.toByteArray();
        } catch (ApiException e) {
            throw e;
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "COMPOSE_FAILED",
                    "Failed to compose Aadhaar/ID A4 page");
        }
    }

    /**
     * Composes an 8-photo (4x2) passport photo grid (35mm x 45mm each) on a single A4 page.
     */
    public byte[] composePassportGrid(byte[] photoBytes, String photoMime) {
        try (PDDocument outDoc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            outDoc.addPage(page);

            BufferedImage photoImg = toBufferedImage(photoBytes, photoMime);
            PDImageXObject photoPd = LosslessFactory.createFromImage(outDoc, photoImg);

            float pageW = page.getMediaBox().getWidth();
            float pageH = page.getMediaBox().getHeight();

            float cellW = 35f * MM_TO_PT;
            float cellH = 45f * MM_TO_PT;
            float gap = 6f * MM_TO_PT;
            int cols = 4;
            int rows = 2;

            float gridW = cols * cellW + (cols - 1) * gap;
            float startX = (pageW - gridW) / 2f;
            float topMargin = 36f;

            try (PDPageContentStream cs = new PDPageContentStream(outDoc, page)) {
                cs.setStrokingColor(210 / 255f, 210 / 255f, 210 / 255f);
                cs.setLineWidth(0.5f);
                for (int r = 0; r < rows; r++) {
                    for (int c = 0; c < cols; c++) {
                        float x = startX + c * (cellW + gap);
                        float y = pageH - topMargin - ((r + 1) * cellH) - (r * gap);
                        cs.drawImage(photoPd, x, y, cellW, cellH);
                        cs.addRect(x, y, cellW, cellH);
                        cs.stroke();
                    }
                }
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            outDoc.save(baos);
            return baos.toByteArray();
        } catch (ApiException e) {
            throw e;
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "COMPOSE_FAILED",
                    "Failed to compose passport photo grid");
        }
    }

    private static BufferedImage toBufferedImage(byte[] bytes, String mime) throws IOException {
        if ("application/pdf".equals(mime)) {
            try (PDDocument doc = Loader.loadPDF(bytes)) {
                PDFRenderer renderer = new PDFRenderer(doc);
                return renderer.renderImageWithDPI(0, 200);
            }
        }
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
        if (img == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CORRUPT_IMAGE", "Unable to decode image file");
        }
        return img;
    }

    private static void drawFitCentered(
            PDPageContentStream cs, PDImageXObject img, float boxX, float boxY, float boxW, float boxH)
            throws IOException {
        float scale = Math.min(boxW / img.getWidth(), boxH / img.getHeight());
        float drawW = img.getWidth() * scale;
        float drawH = img.getHeight() * scale;
        float x = boxX + (boxW - drawW) / 2f;
        float y = boxY + (boxH - drawH) / 2f;
        cs.drawImage(img, x, y, drawW, drawH);
    }
}
