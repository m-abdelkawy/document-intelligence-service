package dev.documentintelligence.repository;

import dev.documentintelligence.TestcontainersConfiguration;
import dev.documentintelligence.domain.Document;
import dev.documentintelligence.domain.DocumentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class})
public class DocumentRepositoryTest {

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp(){
        documentRepository.deleteAll();
    }

    @Test
    void saveAndFindById_persistsUuidV7VersionAndTimestamps(){
        Document created = Document.create(
                "Contract",
                "contract.pdf",
                "application/pdf",
                4096L,
                "docs/contract.pdf"
        );

        Document saved = documentRepository.saveAndFlush(created);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getId().version()).isEqualTo(7);
        assertThat(saved.getVersion()).isZero();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();

        Document reloaded = documentRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getTitle()).isEqualTo("Contract");
        assertThat(reloaded.getStatus()).isEqualTo(DocumentStatus.UPLOADED);
    }

    @Test
    void findByStatusOrderByCreatedAtDesc_filtersAndOrdersNewestFirst() throws InterruptedException{
        Document first = documentRepository.saveAndFlush(
                Document.create("First", "first.pdf", "application/pdf", 100L, null)
        );

        Thread.sleep(5);

        Document second = documentRepository.saveAndFlush(
                Document.create("Second", "second.pdf", "application/pdf", 200L, null)
        );

        Document third = Document.create("Third", "third.pdf", "application/pdf", 300L, null);
        third.markProcessing();
        documentRepository.saveAndFlush(third);

        Page<Document> uploadedPage = documentRepository.findByStatusOrderByCreatedAtDesc(DocumentStatus.UPLOADED, PageRequest.of(0, 10));

        assertThat(uploadedPage.getTotalElements()).isEqualTo(2);
        assertThat(uploadedPage.getContent()).extracting(Document::getId).containsExactly(second.getId(), first.getId());
        assertThat(documentRepository.countByStatus(DocumentStatus.PROCESSING)).isEqualTo(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void optimisticLocking_rejectsStaleVersionUpdate(){
        UUID id = transactionTemplate.execute(status -> {
            Document doc = Document.create("Concurrent Doc", "c.pdf", "application/pdf", 512L, null);
            return documentRepository.saveAndFlush(doc).getId();
        });

        Document workerA = transactionTemplate.execute(status -> documentRepository.findById(id).orElseThrow());
        Document workerB = transactionTemplate.execute(status -> documentRepository.findById(id).orElseThrow());

        // change status through worker A
        transactionTemplate.executeWithoutResult(status ->{
            workerA.markProcessing();
            documentRepository.saveAndFlush(workerA);
        });

        // try the same with worker B and expect a transactoin thrown
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status->{
            workerB.markProcessing();
            documentRepository.saveAndFlush(workerB);
        })).isInstanceOf(ObjectOptimisticLockingFailureException.class);

    }

}
