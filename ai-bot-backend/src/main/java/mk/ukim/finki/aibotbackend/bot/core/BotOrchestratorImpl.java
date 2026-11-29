package mk.ukim.finki.aibotbackend.bot.core;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import mk.ukim.finki.aibotbackend.model.domain.ExtractedPost;
import mk.ukim.finki.aibotbackend.model.domain.ExtractionSession;
import mk.ukim.finki.aibotbackend.model.dto.CreateExtractedPostDto;
import mk.ukim.finki.aibotbackend.model.exception.SessionNotFoundException;
import mk.ukim.finki.aibotbackend.service.domain.BotActionLogService;
import mk.ukim.finki.aibotbackend.service.domain.ExtractedPostService;
import mk.ukim.finki.aibotbackend.service.domain.ExtractionSessionService;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class BotOrchestratorImpl implements BotOrchestrator {
    private final SocialNetworkBot socialNetworkBot;
    private final ExtractionSessionService extractionSessionService;
    private final ExtractedPostService extractedPostService;
    private final BotActionLogService botActionLogService;

    public BotOrchestratorImpl(
            SocialNetworkBot socialNetworkBot,
            ExtractionSessionService extractionSessionService,
            ExtractedPostService extractedPostService,
            BotActionLogService botActionLogService
    ) {
        this.socialNetworkBot = socialNetworkBot;
        this.extractionSessionService = extractionSessionService;
        this.extractedPostService = extractedPostService;
        this.botActionLogService = botActionLogService;
    }

    @Override
    public void runSession(Long sessionId) {
        ExtractionSession session = extractionSessionService
                .findById(sessionId)
                .orElseThrow(() -> new SessionNotFoundException(sessionId));

        try {
            socialNetworkBot.login();

            for (var target : session.getTargets()) {
                List<CreateExtractedPostDto> extracted = socialNetworkBot.execute(
                        target,
                        (action, successful) -> botActionLogService.log(session, action, successful)
                );

                List<ExtractedPost> posts = extracted
                        .stream()
                        .map(dto -> dto.toExtractedPost(session))
                        .toList();

                extractedPostService.saveAll(posts);
            }

            extractionSessionService.complete(sessionId);
        } catch (RuntimeException e) {
            log.error("Extraction session {} failed.", sessionId, e);
            extractionSessionService.fail(sessionId);
        } finally {
            socialNetworkBot.shutdown();
        }
    }
}