package com.exoticfresh.payments;

import com.exoticfresh.orders.CustomerOrder;
import com.exoticfresh.orders.OrderItem;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Generates clean Non-GST Bill of Supply PDF (fresh unprocessed agricultural produce — no GST).
 */
@Service
public class InvoicePdfService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a")
            .withZone(ZoneId.of("Asia/Kolkata"));

    private final QrCodeService qrCodeService;

    public InvoicePdfService(QrCodeService qrCodeService) {
        this.qrCodeService = qrCodeService;
    }

    public byte[] generateBillOfSupplyPdf(CustomerOrder order) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(doc, baos);
            doc.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, new Color(21, 94, 58));
            Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.BLACK);
            Font normalFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);

            Paragraph header = new Paragraph("EXOTICFRESH PUNE — BILL OF SUPPLY (NON-GST)", titleFont);
            doc.add(header);
            doc.add(new Paragraph("Fresh Unprocessed Exotic Vegetables & Fruits | Market Yard, Gultekdi, Pune", subFont));
            doc.add(new Paragraph(" "));

            PdfPTable meta = new PdfPTable(2);
            meta.setWidthPercentage(100);
            meta.addCell(noBorderCell("Order #: " + order.getOrderNumber() + "\nDate: " + FMT.format(order.getCreatedAt())
                    + "\nOrder Type: " + order.getOrderType()
                    + (order.getScheduledDeliveryDate() != null ? "\nDelivery Date: " + order.getScheduledDeliveryDate() : ""), normalFont));
            meta.addCell(noBorderCell("Customer: " + order.getCustomerName()
                    + "\nWhatsApp: " + order.getCustomerPhone()
                    + "\nAddress: " + order.getDeliveryAddress(), normalFont));
            doc.add(meta);
            doc.add(new Paragraph(" "));

            PdfPTable table = new PdfPTable(new float[]{3.5f, 1.4f, 1.1f, 1.3f, 1.5f});
            table.setWidthPercentage(100);
            for (String col : new String[]{"Product", "Pack", "Qty", "Rate (INR)", "Total (INR)"}) {
                PdfPCell c = new PdfPCell(new Phrase(col, boldFont));
                c.setBackgroundColor(new Color(232, 245, 238));
                c.setPadding(6);
                table.addCell(c);
            }
            for (OrderItem item : order.getItems()) {
                table.addCell(paddedCell(item.getProductNameSnapshot() + (item.isSourcedForNextDay() ? " [Next-Day]" : ""), normalFont));
                table.addCell(paddedCell(item.getPackagingSnapshot(), normalFont));
                table.addCell(paddedCell(item.getEffectiveBaseUnits().stripTrailingZeros().toPlainString(), normalFont));
                table.addCell(paddedCell("Rs. " + item.getUnitPriceSnapshot(), normalFont));
                table.addCell(paddedCell("Rs. " + item.getLineSubtotal(), normalFont));
            }
            doc.add(table);
            doc.add(new Paragraph(" "));

            doc.add(new Paragraph("Subtotal: Rs. " + order.getSubtotal(), normalFont));
            if (order.getDiscountAmount().signum() > 0) {
                doc.add(new Paragraph("Wholesale Discount (" + order.getDiscountPercent() + "% — "
                        + order.getAppliedDiscountRule() + "): -Rs. " + order.getDiscountAmount(), normalFont));
            }
            doc.add(new Paragraph("Delivery Fee (" + (order.getDeliveryProvider() != null ? order.getDeliveryProvider() : "Pending")
                    + "): Rs. " + order.getDeliveryFee(), normalFont));
            doc.add(new Paragraph("GST: Rs. 0.00 (Exempt — Fresh Unprocessed Agricultural Produce)", subFont));
            doc.add(new Paragraph("Grand Total: Rs. " + order.getGrandTotal(), boldFont));
            doc.add(new Paragraph("Amount Paid: Rs. " + order.getPaidAmount() + " (" + order.getPaymentStatus() + ")", normalFont));
            doc.add(new Paragraph("Balance Due: Rs. " + order.getBalanceDueAmount(), boldFont));

            if (order.getBalanceDueAmount().signum() > 0 && order.getBalanceQrUpiUri() != null) {
                doc.add(new Paragraph(" "));
                doc.add(new Paragraph("Scan UPI QR Code to pay remaining 50% balance (Rs. " + order.getBalanceDueAmount() + "):", boldFont));
                byte[] qrBytes = qrCodeService.generateQrPngBytes(order.getBalanceQrUpiUri(), 160);
                Image qrImg = Image.getInstance(qrBytes);
                qrImg.scaleAbsolute(130, 130);
                doc.add(qrImg);
            }

            doc.close();
            return baos.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Could not generate PDF Bill of Supply", ex);
        }
    }

    private PdfPCell noBorderCell(String text, Font font) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(4);
        return c;
    }

    private PdfPCell paddedCell(String text, Font font) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setPadding(5);
        return c;
    }
}
