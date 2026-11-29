package mk.ukim.finki.aibotbackend.integration.vezilka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import mk.ukim.finki.aibotbackend.model.enums.DonationStatus;
import mk.ukim.finki.aibotbackend.model.exception.VezilkaIntegrationException;
import org.springframework.stereotype.Component;

/**
 * Placeholder so the application boots before the assignment is implemented.
 * TODO(student): Replace this bean with a real doniraj.vezilka.ai client.
 */
// POST /api/public/v1/donations/text/
@Component
public class StubVezilkaClient implements VezilkaClient {
    private final VezilkaProperties vezilkaProperties;
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public StubVezilkaClient(VezilkaProperties vezilkaProperties) {
        this.vezilkaProperties = vezilkaProperties;
    }

    @Override
    public DonationReceipt submitTextDonation(TextDonationRequest request) {
        try {
            Map<String, Object> item = Map.of(
                    "source_url", request.sourceUrl() == null ? "" : request.sourceUrl(),
                    "text", request.content(),
                    "page_title", request.title() == null ? "" : request.title()
            );
            Map<String, Object> body = Map.of("items", List.of(item));

            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(vezilkaProperties.baseUrl() + "/api/public/v1/donations/text/"))
                    .header("Content-Type", "application/json")
                    .header("X-Donation-Api-Key", vezilkaProperties.apiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                throw new VezilkaIntegrationException(
                        "Vezilka returned HTTP " + response.statusCode() + ": " + response.body());
            }

            JsonNode json = objectMapper.readTree(response.body());
            JsonNode firstResult = json.path("results").get(0);
            if (firstResult == null) {
                throw new VezilkaIntegrationException("Vezilka response had no results: " + response.body());
            }

            // HTTP 200/201 alone does not mean the item was accepted — check per-item status.
            String status = firstResult.path("status").asText();
            String rejectionReason = firstResult.path("rejectionReason").isNull()
                    ? null
                    : firstResult.path("rejectionReason").asText(null);
            if ("rejected".equalsIgnoreCase(status) || rejectionReason != null) {
                throw new VezilkaIntegrationException("Donation rejected by Vezilka: " + rejectionReason);
            }

            String id = firstResult.path("id").asText();
            return new DonationReceipt(id, "status=" + status);
        } catch (VezilkaIntegrationException e) {
            throw e;
        } catch (Exception e) {
            throw new VezilkaIntegrationException("Failed to submit donation to Vezilka.", e);
        }
    }

    @Override
    public DonationStatus checkStatus(String vezilkaReference) {
        try {
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(vezilkaProperties.baseUrl() + "/api/public/v1/donations/" + vezilkaReference + "/"))
                    .header("X-Donation-Api-Key", vezilkaProperties.apiKey())
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                throw new VezilkaIntegrationException(
                        "Vezilka returned HTTP " + response.statusCode() + " while checking status.");
            }

            JsonNode json = objectMapper.readTree(response.body());
            String status = json.path("status").asText();
            return switch (status.toLowerCase()) {
                case "accepted" -> DonationStatus.ACCEPTED;
                case "rejected" -> DonationStatus.REJECTED;
                default -> DonationStatus.SUBMITTED;
            };
        } catch (VezilkaIntegrationException e) {
            throw e;
        } catch (Exception e) {
            throw new VezilkaIntegrationException("Failed to check donation status with Vezilka.", e);
        }
    }
}