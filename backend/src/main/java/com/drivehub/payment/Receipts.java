package com.drivehub.payment;

import com.drivehub.identity.CurrentUser;
import java.io.*;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
class Receipts {
    private final JdbcTemplate db;
    private final String support;
    Receipts(JdbcTemplate db,@Value("${SUPPORT_EMAIL:kamalraj3106@gmail.com}") String support){this.db=db;this.support=support;}
    private static String money(long value){return "INR "+BigDecimal.valueOf(value,2);}
    private static String date(java.sql.Timestamp t){
        return t.toInstant().atZone(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm 'IST'",java.util.Locale.ENGLISH));
    }
    @Transactional(readOnly=true)
    @GetMapping(value="/api/v1/me/bookings/{id}/receipt",produces="application/pdf")
    ResponseEntity<byte[]> download(@AuthenticationPrincipal CurrentUser user,@PathVariable long id)throws IOException{
        var receipt=db.query("""
            SELECT b.*,p.id AS payment_number,p.observed_at,p.provider_payment_id,u.display_name,v.business_name,q.parts,q.labour,
            CASE WHEN c.refund_confirmed THEN 'Refunded' WHEN c.state='RESOLVED' THEN 'Declined'
                 WHEN c.state='OPEN' THEN COALESCE(c.refund_step,'Requested') ELSE 'None' END AS refund
            FROM bookings b JOIN users u ON u.id=b.customer_id JOIN vendors v ON v.id=b.vendor_id
            JOIN payment_orders o ON o.booking_id=b.id JOIN payments p ON p.applied_order_id=o.id
            LEFT JOIN service_requests q ON q.booking_id=b.id
            LEFT JOIN payment_cases c ON c.payment_id=p.id AND c.reason='PAID_CANCELLATION'
            WHERE b.id=? AND b.customer_id=? AND p.captured AND p.provider_status='captured'
            AND p.observed_currency='INR' AND p.observed_amount_minor=b.total_minor
            """,(r,n)->new String[]{
                "Receipt DH-T-"+r.getLong("payment_number")+"   /   Booking #"+id,
                "Customer   "+r.getString("display_name"),"Provider   "+r.getString("business_name"),
                "RENTAL".equals(r.getString("kind"))?r.getString("vehicle_label"):r.getString("service_label"),
                date(r.getTimestamp("starts_at"))+" to "+date(r.getTimestamp("ends_at")),
                r.getObject("parts")==null?r.getInt("quantity")+" x "+money(r.getLong("unit_price_minor")):
                    "Labour "+money(r.getLong("labour"))+"   Parts "+money(r.getLong("parts")),
                "Total   "+money(r.getLong("total_minor")),"Payment   "+r.getString("provider_payment_id"),
                "Captured   "+date(r.getTimestamp("observed_at")),"Refund   "+r.getString("refund"),
                "Support   "+support,"Academic demonstration only. Not a tax invoice."},id,user.id())
                .stream().findFirst().orElseThrow(OrderTransactions::missing);
        try(var pdf=new PDDocument();var bytes=new ByteArrayOutputStream()){
            var page=new PDPage();pdf.addPage(page);
            try(var out=new PDPageContentStream(pdf,page)){
                out.beginText();out.newLineAtOffset(44,730);out.setNonStrokingColor(0.04f,0.18f,0.46f);
                var bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
                out.setFont(bold,26);out.showText("DriveHub");out.newLineAtOffset(0,-38);
                out.setFont(bold,14);out.showText("TEST RECEIPT — NO REAL MONEY CHARGED");
                out.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),11);
                for(String line:receipt){
                    String clean=line.replaceAll("[^ -~]","?");
                    for(int i=0;i<clean.length();i+=48){
                        out.newLineAtOffset(0,i==0?-29:-14);
                        out.showText(clean.substring(i,Math.min(clean.length(),i+48)));
                    }
                }
                out.endText();
            }
            pdf.save(bytes);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("Content-Disposition","attachment; filename=DriveHub-"+id+".pdf").body(bytes.toByteArray());
        }
    }
}
