package com.doc.spring_rag.message;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface MessageRepository extends JpaRepository<Message, UUID> {

    @Query(
            "select coalesce(max(m.sequence),0) from Message m where m.chat.id = :chatId"
    )
    long maxSeqForChat(@Param("chatId") UUID chatId);

    List<Message> findAllByChat_IdOrderBySequenceDesc(UUID chatId, Pageable pageable);

    List<Message> findAllByChat_IdAndSequenceLessThanOrderBySequenceDesc(UUID chatId,
                                                                         long sequence, Pageable pageable);

}
