package com.event.backend.modules.dashboard.dto;

import com.event.backend.modules.user.entity.UserAccount;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.Map;

/** สรุปตามบทบาทของผู้เรียก มีเฉพาะส่วนของบทบาทนั้น ส่วนอื่นเป็น null และไม่ถูกส่งออก */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DashboardView(UserAccount.Role role, Admin admin, Organizer organizer, Vendor vendor) {

    public record Admin(Users users, Events events, long pendingOrganizerRequests, long suspendedAccounts,
                        long bannedAccounts, Attention attention) {
    }

    public record Users(long total, long organizers, long vendors, long admins) {
    }

    public record Events(long total, long pendingApproval, long open) {
    }

    /** เรื่องที่ Admin ต้องตรวจ: คืนเงินเลยกำหนด กรณีที่ยังเปิดอยู่ อุทธรณ์ที่รอ และสลิปที่ผู้จัดงานไม่ตรวจหลังเตือนแล้ว */
    public record Attention(long overdueRefunds, long openCases, long pendingAppeals, long escalatedSlips) {
    }

    /** บูธและผู้ค้านับเฉพาะงานที่ยังไม่ยกเลิกหรือจบ */
    public record Organizer(long eventsTotal, long eventsOpen, Booths booths, long vendorsBooked,
                            Revenue revenue, Todo todo) {
    }

    /** booked คือบูธที่มีการจองที่ยังเปิดอยู่ available = ทั้งหมด หักปิดใช้งาน หักที่จองแล้ว */
    public record Booths(long total, long booked, long available, long disabled) {
    }

    /** total คือค่าเช่ารวมของการจองที่ยังเปิดอยู่ received คือยอดที่ตรวจรับรองแล้ว outstanding คือส่วนที่ยังค้าง */
    public record Revenue(BigDecimal total, BigDecimal received, BigDecimal outstanding) {
    }

    public record Todo(long bookingsToReview, long slipsToReview, long bookingsToAllocate, long refundsPending,
                       long refundsOverdue) {
    }

    /** bookings นับการจองของตัวเองแยกตามสถานะ ครบทุกสถานะ ค่าเป็น 0 ได้ */
    public record Vendor(Map<String, Long> bookings, long upcomingEvents, BigDecimal paid, BigDecimal outstanding,
                         long slipsAwaitingReview, long refundsPending, BigDecimal refundsPendingAmount) {
    }
}
