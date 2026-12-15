package com.printq;

import com.printq.dto.UploadDtos.*;
import com.printq.entity.ShopPricing;
import com.printq.exception.ApiException;
import com.printq.service.FileMagicValidator;
import com.printq.service.PageRangeParser;
import com.printq.service.PricingService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PageRangeAndPricingTest {

    private final PageRangeParser parser = new PageRangeParser();
    private final PricingService pricingService = new PricingService(parser);
    private final FileMagicValidator magicValidator = new FileMagicValidator();

    private static ShopPricing defaultPricing() {
        ShopPricing p = new ShopPricing();
        p.setBwSinglePaise(200);
        p.setBwDoublePaise(300);
        p.setColorSinglePaise(1000);
        p.setColorDoublePaise(1800);
        p.setA3MultiplierBps(20000);
        p.setAadhaar2upPaise(1000);
        p.setPassportGridPaise(3000);
        return p;
    }

    @Test
    void pageRangeParsingAndDeduplication() {
        assertEquals(10, parser.countSelectedPages("all", 10));
        assertEquals(4, parser.countSelectedPages("1-3, 5", 10));
        assertEquals(4, parser.countSelectedPages("1-3, 2-4", 10)); // deduplicated

        assertThrows(ApiException.class, () -> parser.countSelectedPages("5-2", 10));
        assertThrows(ApiException.class, () -> parser.countSelectedPages("1-11", 10));
        assertThrows(ApiException.class, () -> parser.countSelectedPages("0,2", 10));
        assertThrows(ApiException.class, () -> parser.countSelectedPages("abc", 10));
    }

    @Test
    void pricingCalculationAcrossModesAndPaperSizes() {
        ShopPricing p = defaultPricing();

        // 3 pages BW double-sided, 2 copies -> (1*300 + 1*200) * 2 = 1000 paise
        QuoteItemResponse bwDouble = pricingService.calculateLine(p, new QuoteItemRequest(
                PrintMode.STANDARD, 2, ColorMode.BW, Sided.DOUBLE,
                PaperSize.A4, Orientation.PORTRAIT, "1-3", 5));
        assertEquals(6, bwDouble.billablePages());
        assertEquals(1000, bwDouble.lineTotalPaise());

        // 2 pages Color single-sided on A3 -> (2 * 1000) * 2.0 = 4000 paise
        QuoteItemResponse colorA3 = pricingService.calculateLine(p, new QuoteItemRequest(
                PrintMode.STANDARD, 1, ColorMode.COLOR, Sided.SINGLE,
                PaperSize.A3, Orientation.LANDSCAPE, "1-2", 5));
        assertEquals(2, colorA3.billablePages());
        assertEquals(4000, colorA3.lineTotalPaise());

        // Aadhaar 2-up, 2 copies -> 2 * 1000 = 2000 paise
        QuoteItemResponse aadhaar = pricingService.calculateLine(p, new QuoteItemRequest(
                PrintMode.AADHAAR_ID_2UP, 2, ColorMode.COLOR, Sided.SINGLE,
                PaperSize.A4, Orientation.PORTRAIT, "all", 1));
        assertEquals(2, aadhaar.billablePages());
        assertEquals(2000, aadhaar.lineTotalPaise());

        // Passport grid, 1 copy -> 3000 paise
        QuoteItemResponse passport = pricingService.calculateLine(p, new QuoteItemRequest(
                PrintMode.PASSPORT_GRID, 1, ColorMode.COLOR, Sided.SINGLE,
                PaperSize.A4, Orientation.PORTRAIT, "all", 1));
        assertEquals(1, passport.billablePages());
        assertEquals(3000, passport.lineTotalPaise());
    }

    @Test
    void magicByteValidationRejectsSpoofedFiles() {
        assertEquals("application/pdf", magicValidator.detectAndValidateMime("%PDF-1.7\n...".getBytes()));
        assertEquals("image/jpeg", magicValidator.detectAndValidateMime(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}));
        assertEquals("image/png", magicValidator.detectAndValidateMime(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}));

        assertThrows(ApiException.class, () -> magicValidator.detectAndValidateMime("MZ-fake-exe".getBytes()));
        assertThrows(ApiException.class, () -> magicValidator.detectAndValidateMime(new byte[]{1, 2}));
    }
}
