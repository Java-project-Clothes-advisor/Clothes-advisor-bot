package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.spbstu.clothesadvisor.common.entity.UserActivity;

import java.util.List;

public interface UserActivityRepository extends JpaRepository<UserActivity, UserActivity.UserActivityId> {
    @Query("SELECT ua FROM UserActivity ua WHERE ua.user.chatId = :chatId")
    List<UserActivity> findByUserChatId(@Param("chatId") Long chatId);

    void deleteByUserChatIdAndActivityActivityName(Long chatId, String activityName);

    void deleteByUserChatId(Long chatId);
}
