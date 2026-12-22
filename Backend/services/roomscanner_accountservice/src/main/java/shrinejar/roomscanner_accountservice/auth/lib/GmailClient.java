package shrinejar.roomscanner_accountservice.auth.lib;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** Sends emails through Gmail's SMTP server, set up under spring.mail in application.properties. */
@Component
public class GmailClient {

    private static final Logger log = LoggerFactory.getLogger(GmailClient.class);

    private final JavaMailSender mailSender;
    private final String senderAddress;

    GmailClient(JavaMailSender mailSender, @Value("${spring.mail.username}") String senderAddress) {
        this.mailSender = mailSender;
        this.senderAddress = senderAddress;
    }

    // Runs in the background, so nobody waits for Gmail. A failure is only logged
    @Async
    public void sendActivationEmail(UUID accountId, String recipient, String activationLink) {
        SimpleMailMessage email = new SimpleMailMessage();
        email.setFrom("RoomScanner <" + senderAddress + ">");
        email.setTo(recipient);
        email.setSubject("Activate your RoomScanner account");
        email.setText("""
            Welcome to RoomScanner!

            Open this link to activate your account:
            %s

            After that, you can sign in with your email or phone number.
            The link expires, so please use it soon.

            If you did not create this account, you can ignore this email.
            """.formatted(activationLink));

        try {
            mailSender.send(email);
        } catch (MailException e) {
            // Gmail repeats the address in some errors, and the log should only hold the account id
            String reason = NestedExceptionUtils.getMostSpecificCause(e).toString().replace(recipient, "(email)");
            log.warn("Could not send the activation email of account {}: {}", accountId, reason);
        }
    }
}
