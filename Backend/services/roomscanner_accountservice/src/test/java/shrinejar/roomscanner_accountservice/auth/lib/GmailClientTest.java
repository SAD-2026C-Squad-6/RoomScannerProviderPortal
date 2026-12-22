package shrinejar.roomscanner_accountservice.auth.lib;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** The activation email, with the connection to Gmail faked. */
@ExtendWith(OutputCaptureExtension.class)
class GmailClientTest {

    private static final String LINK = "https://pp.test/activate?token=abc";

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final GmailClient client = new GmailClient(mailSender, "team@gmail.com");

    @Test
    void theActivationEmailGoesToTheUserAndHoldsTheLink() {
        client.sendActivationEmail(UUID.randomUUID(), "minh@gmail.com", LINK);

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(sent.capture());
        assertThat(sent.getValue().getFrom()).isEqualTo("RoomScanner <team@gmail.com>");
        assertThat(sent.getValue().getTo()).containsExactly("minh@gmail.com");
        assertThat(sent.getValue().getText()).containsOnlyOnce(LINK);
    }

    @Test
    void aFailureAtGmailIsLoggedWithoutTheAddress(CapturedOutput output) {
        UUID accountId = UUID.randomUUID();
        doThrow(new MailSendException("550 The account <minh@gmail.com> does not exist")).when(mailSender).send(any(SimpleMailMessage.class));

        assertThatCode(() -> client.sendActivationEmail(accountId, "minh@gmail.com", LINK)).doesNotThrowAnyException();

        assertThat(output).contains(accountId.toString(), "550 The account <(email)> does not exist").doesNotContain("minh@gmail.com");
    }
}
