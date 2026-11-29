package mk.ukim.finki.aibotbackend.service.domain.impl;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import mk.ukim.finki.aibotbackend.integration.vezilka.DonationReceipt;
import mk.ukim.finki.aibotbackend.integration.vezilka.TextDonationRequest;
import mk.ukim.finki.aibotbackend.integration.vezilka.VezilkaClient;
import mk.ukim.finki.aibotbackend.model.domain.DonationBatch;
import mk.ukim.finki.aibotbackend.model.domain.ExtractedPost;
import mk.ukim.finki.aibotbackend.model.enums.DonationStatus;
import mk.ukim.finki.aibotbackend.model.exception.DonationBatchNotFoundException;
import mk.ukim.finki.aibotbackend.model.exception.InvalidDonationStateException;
import mk.ukim.finki.aibotbackend.repository.DonationBatchRepository;
import mk.ukim.finki.aibotbackend.service.domain.DonationService;
import mk.ukim.finki.aibotbackend.service.domain.ExtractedPostService;
import org.springframework.stereotype.Service;

@Service
public class DonationServiceImpl implements DonationService {
    private final DonationBatchRepository donationBatchRepository;
    private final ExtractedPostService extractedPostService;
    private final VezilkaClient vezilkaClient;

    public DonationServiceImpl(
            DonationBatchRepository donationBatchRepository,
            ExtractedPostService extractedPostService,
            VezilkaClient vezilkaClient
    ) {
        this.donationBatchRepository = donationBatchRepository;
        this.extractedPostService = extractedPostService;
        this.vezilkaClient = vezilkaClient;
    }

    @Override
    public List<DonationBatch> findAll() {
        return donationBatchRepository.findAll();
    }

    @Override
    public Optional<DonationBatch> findById(Long id) {
        return donationBatchRepository.findById(id);
    }

    @Override
    public DonationBatch createBatch(List<Long> postIds) {
        List<ExtractedPost> posts = extractedPostService.findAllById(postIds);
        DonationBatch batch = new DonationBatch(DonationStatus.DRAFT);
        batch = donationBatchRepository.save(batch);

        for (ExtractedPost post : posts) {
            post.setDonationBatch(batch);
        }
        extractedPostService.saveAll(posts);
        batch.getPosts().addAll(posts);
        return batch;
    }

    @Override
    public DonationBatch approve(Long id) {
        DonationBatch batch = getOrThrow(id);
        if (batch.getStatus() != DonationStatus.DRAFT) {
            throw new InvalidDonationStateException(id, batch.getStatus());
        }
        batch.setStatus(DonationStatus.APPROVED);
        return donationBatchRepository.save(batch);
    }

    @Override
    public DonationBatch submit(Long id) {
        DonationBatch batch = getOrThrow(id);
        if (batch.getStatus() != DonationStatus.APPROVED) {
            throw new InvalidDonationStateException(id, batch.getStatus());
        }

        String content = batch.getPosts().stream()
                .map(ExtractedPost::getContent)
                .filter(c -> c != null && !c.isBlank())
                .reduce((a, b) -> a + "\n\n---\n\n" + b)
                .orElse("");
        String sourceUrl = batch.getPosts().isEmpty() ? null : batch.getPosts().get(0).getSourceUrl();
        String title = "Reddit posts batch #" + batch.getId();

        DonationReceipt receipt = vezilkaClient.submitTextDonation(
                new TextDonationRequest(title, content, sourceUrl));

        batch.setVezilkaReference(receipt.reference());
        batch.setSubmittedAt(LocalDateTime.now());
        batch.setStatus(DonationStatus.SUBMITTED);
        return donationBatchRepository.save(batch);
    }

    @Override
    public void refreshSubmittedStatuses() {
        for (DonationBatch batch : donationBatchRepository.findAllByStatus(DonationStatus.SUBMITTED)) {
            if (batch.getVezilkaReference() == null) {
                continue;
            }
            DonationStatus latest = vezilkaClient.checkStatus(batch.getVezilkaReference());
            if (latest != batch.getStatus()) {
                batch.setStatus(latest);
                donationBatchRepository.save(batch);
            }
        }
    }

    private DonationBatch getOrThrow(Long id) {
        return donationBatchRepository.findById(id)
                .orElseThrow(() -> new DonationBatchNotFoundException(id));
    }
}