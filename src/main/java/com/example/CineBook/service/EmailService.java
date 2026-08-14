package com.example.CineBook.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface EmailService {
    /**
     * Send reset password by email
     */
    void sendResetPasswordByEmail(String to, String username, String newResetPassword);
    
    /**
     * Send booking confirmation email after successful payment
     */
    void sendBookingConfirmationEmail(String to, UUID bookingId, String bookingCode, String movieTitle, 
                                     LocalDateTime showtimeDate, List<String> seatNames, BigDecimal totalAmount);
    
    /**
     * Send refund confirmation email
     */
    void sendRefundConfirmationEmail(String to, UUID bookingId, BigDecimal refundAmount, String reason);

    void sendResetPasswordEmail(String toEmail, String resetLink);
}
