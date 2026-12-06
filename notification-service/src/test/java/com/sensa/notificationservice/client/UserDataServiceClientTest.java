package com.sensa.notificationservice.client;

import com.sensa.notificationservice.dto.kafka.UserLocationResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class UserDataServiceClientTest {

    private RestTemplate restTemplate;
    private MockRestServiceServer server;
    private UserDataServiceClient client;

    @BeforeEach
    void setUp() {
        restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        client = new UserDataServiceClient(restTemplate);
        ReflectionTestUtils.setField(client, "userDataServiceUrl", "http://localhost:8000");
    }

    @Test
    void radiusRequest_UsesNearbyEndpoint() {
        server.expect(requestTo(
                        "http://localhost:8000/api/v1/users/nearby?radiusKm=5.0&city=Warsaw&street=Main%20St"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        List<UserLocationResponse> recipients =
                client.getRecipientsByLocation("Warsaw", "Main St", 5.0);

        assertTrue(recipients.isEmpty());
        server.verify();
    }

    @Test
    void noRadius_UsesLocationEndpoint() {
        server.expect(requestTo("http://localhost:8000/api/v1/users/location?city=Warsaw&street=Main%20St"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        List<UserLocationResponse> recipients =
                client.getRecipientsByLocation("Warsaw", "Main St", null);

        assertTrue(recipients.isEmpty());
        server.verify();
    }

    @Test
    void nearbyFailure_FallsBackToExactStreet() {
        String recipientJson = """
                [{"userId":"00000000-0000-0000-0000-000000000001",
                  "email":"user@example.com","phoneNumber":"123",
                  "deviceToken":"token","firstName":"Jan","lastName":"Kowalski",
                  "push":true,"emailEnabled":false,"sms":true}]
                """;

        server.expect(requestTo(
                        "http://localhost:8000/api/v1/users/nearby?radiusKm=2.5&city=Warsaw&street=Main%20St"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        server.expect(requestTo("http://localhost:8000/api/v1/users/location?city=Warsaw&street=Main%20St"))
                .andRespond(withSuccess(recipientJson, MediaType.APPLICATION_JSON));

        List<UserLocationResponse> recipients =
                client.getRecipientsByLocation("Warsaw", "Main St", 2.5);

        assertEquals(1, recipients.size());
        assertEquals("user@example.com", recipients.get(0).email());
        server.verify();
    }
}
