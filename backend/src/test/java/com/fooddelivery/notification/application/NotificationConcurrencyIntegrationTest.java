package com.fooddelivery.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.fooddelivery.notification.domain.NotificationChannel;
import com.fooddelivery.notification.domain.NotificationOutbox;
import com.fooddelivery.notification.domain.NotificationOutboxStatus;
import com.fooddelivery.notification.infrastructure.NotificationOutboxRepository;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

@SpringBootTest
class NotificationConcurrencyIntegrationTest {

    @Autowired private NotificationOutboxProcessor outboxProcessor;
    @Autowired private NotificationOutboxRepository outboxRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean private EmailSender emailSender;

    private UUID recipientId;

    @BeforeEach
    void setUp() {
        cleanAll();
        User u = new User();
        u.setEmail("notif-conc@test.com");
        u.setFullName("Concurrent Recipient");
        u.setPhone("8100000001");
        u.setPasswordHash("hashed");
        u.setRole(User.UserRole.CUSTOMER);
        u.setStatus(UserStatus.ACTIVE);
        recipientId = userRepository.save(u).getId();
    }

    @AfterEach
    void tearDown() {
        reset(emailSender);
        cleanAll();
    }

    private void cleanAll() {
        jdbcTemplate.update("DELETE FROM notification_outbox");
        userRepository.deleteAll();
    }

    @Test
    void concurrentProcessors_neverDoubleSendDueEmailsAcrossRepeatedRounds() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            for (int round = 0; round < 5; round++) {
                List<UUID> sentIds = Collections.synchronizedList(new ArrayList<>());
                doAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    sentIds.add(id);
                    return null;
                }).when(emailSender).send(any(), anyString(), anyString(), anyString(), anyString());

                Instant now = Instant.now().minusSeconds(5);
                for (int i = 0; i < 10; i++) {
                    NotificationOutbox row = new NotificationOutbox();
                    row.setEventId("CONC_R" + round + "_" + i);
                    row.setRecipientUserId(recipientId);
                    row.setChannel(NotificationChannel.EMAIL);
                    row.setType("ORDER_PAID");
                    row.setTitle("Paid");
                    row.setBody("Body");
                    row.setStatus(NotificationOutboxStatus.PENDING);
                    row.setAttempts(0);
                    row.setNextAttemptAt(now);
                    row.setCreatedAt(now);
                    outboxRepository.saveAndFlush(row);
                }

                CountDownLatch ready = new CountDownLatch(6);
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Integer>> futures = new ArrayList<>();
                for (int t = 0; t < 6; t++) {
                    futures.add(pool.submit(() -> {
                        ready.countDown();
                        start.await();
                        return outboxProcessor.processDueOutbox();
                    }));
                }

                ready.await();
                start.countDown();

                int totalHandled = 0;
                for (Future<Integer> f : futures) {
                    totalHandled += f.get();
                }

                assertThat(totalHandled).isEqualTo(10);
                assertThat(sentIds).hasSize(10);
                Set<UUID> uniqueIds = ConcurrentHashMap.newKeySet();
                uniqueIds.addAll(sentIds);
                assertThat(uniqueIds).hasSize(10);

                assertThat(outboxRepository.findAll())
                        .hasSize(10)
                        .allMatch(n -> n.getStatus() == NotificationOutboxStatus.SENT);

                jdbcTemplate.update("DELETE FROM notification_outbox");
            }
        } finally {
            pool.shutdown();
        }
    }
}
