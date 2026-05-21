package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.spbstu.clothesadvisor.common.entity.WardrobeItem;

import java.util.List;

public interface WardrobeItemRepository extends JpaRepository<WardrobeItem, Long> {

    @Query("SELECT w FROM WardrobeItem w WHERE w.user.chatId = :chatId AND w.deleted = false")
    List<WardrobeItem> findActiveByUserChatId(@Param("chatId") Long chatId);

    @Query("SELECT w FROM WardrobeItem w WHERE w.user.chatId = :chatId")
    List<WardrobeItem> findByUserChatId(@Param("chatId") Long chatId);

    @Query("SELECT COUNT(w) FROM WardrobeItem w WHERE w.user.chatId = :chatId AND w.deleted = false")
    long countActiveByUserChatId(@Param("chatId") Long chatId);
}
