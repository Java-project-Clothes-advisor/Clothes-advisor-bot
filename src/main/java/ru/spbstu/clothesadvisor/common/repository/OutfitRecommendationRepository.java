package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.spbstu.clothesadvisor.common.entity.OutfitRecommendation;

import java.util.List;

public interface OutfitRecommendationRepository extends JpaRepository<OutfitRecommendation, Long> {
    @Query("SELECT r FROM OutfitRecommendation r WHERE r.user.chatId = :chatId ORDER BY r.createdAt DESC")
    List<OutfitRecommendation> findByUserChatIdOrderByCreatedAtDesc(@Param("chatId") Long chatId);
}
