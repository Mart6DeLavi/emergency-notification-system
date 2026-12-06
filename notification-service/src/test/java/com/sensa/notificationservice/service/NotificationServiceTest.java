package com.sensa.notificationservice.service;

import com.sensa.notificationservice.client.TemplateServiceClient;
import com.sensa.notificationservice.client.UserDataServiceClient;
import com.sensa.notificationservice.config.RabbitMQConfig;
import com.sensa.notificationservice.dto.BroadcastRequest;
import com.sensa.notificationservice.dto.BroadcastResponse;
import com.sensa.notificationservice.dto.NotificationRequest;
import com.sensa.notificationservice.dto.NotificationResponse;
import com.sensa.notificationservice.dto.kafka.EmergencyConfirmedEvent;
import com.sensa.notificationservice.dto.kafka.NotificationDeliveryEvent;
import com.sensa.notificationservice.dto.kafka.UserLocationResponse;
import com.sensa.notificationservice.entity.Notification;
import com.sensa.notificationservice.exception.NotificationNotFoundException;
import com.sensa.notificationservice.mapper.NotificationMapper;
import com.sensa.notificationservice.model.NotificationChannel;
import com.sensa.notificationservice.model.NotificationStatus;
import com.sensa.notificationservice.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private NotificationMapper notificationMapper;

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private TemplateServiceClient templateServiceClient;

    @Mock
    private UserDataServiceClient userDataServiceClient;

    @Mock
    private EmailTemplateRenderer emailTemplateRenderer;

    @InjectMocks
    private NotificationService notificationService;

    private final UUID userId = UUID.randomUUID();

    @Test
    void createNotification_Success() {
        NotificationRequest request = NotificationRequest.builder()
                .templateName("alert-template")
                .title("Emergency Alert")
                .content("Evacuation required")
                .channel(NotificationChannel.PUSH)
                .build();

        Notification entity = Notification.builder()
                .id("1")
                .userId(userId)
                .templateName("alert-template")
                .title("Emergency Alert")
                .content("Evacuation required")
                .channel(NotificationChannel.PUSH)
                .status(NotificationStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        NotificationResponse response = NotificationResponse.builder()
                .id("1")
                .userId(userId)
                .templateName("alert-template")
                .title("Emergency Alert")
                .content("Evacuation required")
                .channel(NotificationChannel.PUSH)
                .status(NotificationStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        when(notificationMapper.toEntity(request, userId)).thenReturn(entity);
        when(notificationRepository.save(entity)).thenReturn(entity);
        when(notificationMapper.toResponse(entity)).thenReturn(response);

        NotificationResponse result = notificationService.createNotification(request, userId);

        assertNotNull(result);
        assertEquals("Emergency Alert", result.title());
        assertEquals(NotificationChannel.PUSH, result.channel());
        verify(notificationRepository).save(entity);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), any(), any(Object.class));
    }

    @Test
    void getMyNotifications_ReturnsList() {
        Notification entity = Notification.builder()
                .id("1")
                .userId(userId)
                .templateName("test")
                .title("Test")
                .content("Test content")
                .channel(NotificationChannel.PUSH)
                .status(NotificationStatus.PENDING)
                .build();

        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(entity));
        when(notificationMapper.toResponse(entity)).thenReturn(mock(NotificationResponse.class));

        List<NotificationResponse> result = notificationService.getMyNotifications(userId);

        assertFalse(result.isEmpty());
        verify(notificationRepository).findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Test
    void getNotification_Success() {
        Notification entity = Notification.builder()
                .id("1")
                .userId(userId)
                .title("Test")
                .build();

        when(notificationRepository.findByIdAndUserId("1", userId)).thenReturn(Optional.of(entity));
        when(notificationMapper.toResponse(entity)).thenReturn(mock(NotificationResponse.class));

        NotificationResponse result = notificationService.getNotification("1", userId);

        assertNotNull(result);
    }

    @Test
    void getNotification_NotFound() {
        when(notificationRepository.findByIdAndUserId("99", userId)).thenReturn(Optional.empty());

        assertThrows(NotificationNotFoundException.class,
                () -> notificationService.getNotification("99", userId));
    }

    @Test
    void deleteNotification_Success() {
        when(notificationRepository.deleteByIdAndUserId("1", userId)).thenReturn(1L);

        assertDoesNotThrow(() -> notificationService.deleteNotification("1", userId));
    }

    @Test
    void deleteNotification_NotFound() {
        when(notificationRepository.deleteByIdAndUserId("99", userId)).thenReturn(0L);

        assertThrows(NotificationNotFoundException.class,
                () -> notificationService.deleteNotification("99", userId));
    }

    @Test
    void broadcast_PassesRadiusToRecipientLookup() {
        BroadcastRequest request = BroadcastRequest.builder()
                .title("Flood alert")
                .message("Evacuate")
                .alertType("FLOOD")
                .city("Warsaw")
                .street("Main St")
                .radiusKm(3.5)
                .build();

        when(emailTemplateRenderer.render(anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("<html>Email</html>");
        when(userDataServiceClient.getRecipientsByLocation("Warsaw", "Main St", 3.5))
                .thenReturn(List.of());

        BroadcastResponse response = notificationService.broadcast(request, userId, true, "radius-test");

        assertNotNull(response);
        verify(userDataServiceClient).getRecipientsByLocation("Warsaw", "Main St", 3.5);
        verify(userDataServiceClient, never()).getRecipientsByLocation(anyString(), anyString());
    }

    @Test
    void handleEmergencyConfirmed_RendersAndBroadcasts() {
        EmergencyConfirmedEvent event = EmergencyConfirmedEvent.builder()
                .emergencyId(100L)
                .title("Fire alert")
                .description("Big fire")
                .city("Warsaw")
                .street("Main St")
                .templateName("emergency-alert")
                .templateData(Map.of("city", "Warsaw", "street", "Main St"))
                .build();

        when(templateServiceClient.getTemplateContent("emergency-alert"))
                .thenReturn("Alert in {{city}} on {{street}}");
        when(emailTemplateRenderer.detectType(anyString())).thenReturn("fire");
        when(emailTemplateRenderer.render(anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("<html>Email</html>");

        UserLocationResponse recipient = UserLocationResponse.builder()
                .userId(userId)
                .email("user@example.com")
                .phoneNumber("123456789")
                .deviceToken("fcm-token")
                .firstName("John")
                .lastName("Doe")
                .push(true)
                .emailEnabled(true)
                .sms(false)
                .build();

        when(userDataServiceClient.getRecipientsByLocation("Warsaw", "Main St"))
                .thenReturn(List.of(recipient));

        NotificationDeliveryEvent pushEvent = NotificationDeliveryEvent.builder()
                .userId(userId)
                .email("user@example.com")
                .phoneNumber("123456789")
                .deviceToken("fcm-token")
                .channel("PUSH")
                .title("Fire alert")
                .content("Alert in Warsaw on Main St")
                .build();
        NotificationDeliveryEvent emailEvent = NotificationDeliveryEvent.builder()
                .userId(userId)
                .email("user@example.com")
                .phoneNumber("123456789")
                .deviceToken("fcm-token")
                .channel("EMAIL")
                .title("Fire alert")
                .content("<html>Email</html>")
                .build();

        when(notificationMapper.toDeliveryEvent(eq(recipient), eq("PUSH"), eq("Fire alert"), eq("Alert in Warsaw on Main St")))
                .thenReturn(pushEvent);
        when(notificationMapper.toDeliveryEvent(eq(recipient), eq("EMAIL"), eq("Fire alert"), eq("<html>Email</html>")))
                .thenReturn(emailEvent);

        notificationService.handleEmergencyConfirmed(event);

        verify(rabbitTemplate).convertAndSend(RabbitMQConfig.DELIVERY_QUEUE, pushEvent);
        verify(rabbitTemplate).convertAndSend(RabbitMQConfig.DELIVERY_QUEUE, emailEvent);
    }

    @Test
    void handleEmergencyConfirmed_NoRecipients_NoDelivery() {
        EmergencyConfirmedEvent event = EmergencyConfirmedEvent.builder()
                .emergencyId(101L)
                .title("Fire alert")
                .city("Warsaw")
                .street("Main St")
                .templateName("emergency-alert")
                .templateData(Map.of())
                .build();

        when(templateServiceClient.getTemplateContent("emergency-alert"))
                .thenReturn("Alert");
        when(emailTemplateRenderer.detectType(anyString())).thenReturn("other");
        when(emailTemplateRenderer.render(anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("<html>Email</html>");
        when(userDataServiceClient.getRecipientsByLocation("Warsaw", "Main St"))
                .thenReturn(List.of());

        notificationService.handleEmergencyConfirmed(event);

        verify(rabbitTemplate, never()).convertAndSend(anyString(), any(), any(Object.class));
    }
}
