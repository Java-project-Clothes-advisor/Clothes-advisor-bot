package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.spbstu.clothesadvisor.common.entity.UserProfile;

import java.util.Optional;

public interface UserProfileRepository extends JpaRepository<UserProfile, Long> {
    // userId == chatId via @MapsId — findById(chatId) works directly
    default Optional<UserProfile> findByChatId(Long chatId) {
        return findById(chatId);
    }
}
