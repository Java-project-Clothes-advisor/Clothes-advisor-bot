package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.spbstu.clothesadvisor.common.entity.AdminApiKey;
import java.util.Optional;

public interface AdminApiKeyRepository extends JpaRepository<AdminApiKey, Long> {
    Optional<AdminApiKey> findByKeyHashAndActiveTrue(String keyHash);
}
