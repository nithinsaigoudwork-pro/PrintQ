package com.printq.service;

import com.printq.dto.UploadDtos.*;
import com.printq.entity.ShopPricing;
import org.springframework.stereotype.Service;

@Service
public class PricingService {

    private final PageRangeParser pageRangeParser;

    public PricingService(PageRangeParser pageRangeParser) {
        this.pageRangeParser = pageRangeParser;
    }

    public QuoteItemResponse calculateLine(ShopPricing pricing, QuoteItemRequest item) {
        if (item.mode() == PrintMode.AADHAAR_ID_2UP) {
            int perCopy = applyPaperMultiplier(pricing.getAadhaar2upPaise(), item.paperSize(), pricing.getA3MultiplierBps());
            int total = Math.multiplyExact(perCopy, item.copies());
            return new QuoteItemResponse(item.copies(), total);
        }

        if (item.mode() == PrintMode.PASSPORT_GRID) {
            int perCopy = applyPaperMultiplier(pricing.getPassportGridPaise(), item.paperSize(), pricing.getA3MultiplierBps());
            int total = Math.multiplyExact(perCopy, item.copies());
            return new QuoteItemResponse(item.copies(), total);
        }

        int selectedPages = pageRangeParser.countSelectedPages(item.pageRange(), item.totalPages());
        int singleRate = item.colorMode() == ColorMode.COLOR
                ? pricing.getColorSinglePaise()
                : pricing.getBwSinglePaise();
        int doubleRate = item.colorMode() == ColorMode.COLOR
                ? pricing.getColorDoublePaise()
                : pricing.getBwDoublePaise();

        int perCopyPaise;
        if (item.sided() == Sided.DOUBLE && selectedPages > 1) {
            int doubleSheets = selectedPages / 2;
            int remainderSingle = selectedPages % 2;
            perCopyPaise = (doubleSheets * doubleRate) + (remainderSingle * singleRate);
        } else {
            perCopyPaise = selectedPages * singleRate;
        }

        perCopyPaise = applyPaperMultiplier(perCopyPaise, item.paperSize(), pricing.getA3MultiplierBps());
        int total = Math.multiplyExact(perCopyPaise, item.copies());
        int billablePages = Math.multiplyExact(selectedPages, item.copies());
        return new QuoteItemResponse(billablePages, total);
    }

    private static int applyPaperMultiplier(int amountPaise, PaperSize paperSize, int a3MultiplierBps) {
        if (paperSize == PaperSize.A3) {
            return (int) Math.round((amountPaise * (double) a3MultiplierBps) / 10000.0);
        }
        return amountPaise;
    }
}
