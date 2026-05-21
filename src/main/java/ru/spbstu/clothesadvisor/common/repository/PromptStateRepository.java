package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.spbstu.clothesadvisor.common.entity.PromptState;
import java.util.Optional;

public interface PromptStateRepository extends JpaRepository<PromptState, Long> {
    Optional<PromptState> findByNameOfStatus(String status);
}
