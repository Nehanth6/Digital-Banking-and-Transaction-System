package com.nexabank.auth;

import java.nio.file.*;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class MailSandbox {
    record Letter(String address, String page, String token) {}
    private final Path directory;
    private final String origin;

    MailSandbox(@Value("${SANDBOX_DIR:.sandbox}") String path,
                @Value("${WEB_ORIGIN:http://localhost:8080}") String origin) {
        this.directory = Path.of(path);
        this.origin = origin;
    }

    // Only local files. A fragment stays out of HTTP request URLs and access logs.
    @TransactionalEventListener
    public void deliver(Letter letter) {
        try {
            Files.createDirectories(directory);
            var file = Files.createTempFile(directory, letter.page() + "-", ".txt");
            Files.writeString(file, "To: " + letter.address() + "\n" +
                origin + "/" + letter.page() + "#" + letter.token() + "\n");
        } catch (IOException failure) {
            org.slf4j.LoggerFactory.getLogger(getClass()).error("Local mail sandbox unavailable");
        }
    }
}
