package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.spbstu.clothesadvisor.common.entity.Season;
import java.util.Optional;

public interface SeasonRepository extends JpaRepository<Season, Long> {
    Optional<Season> findBySeasonName(String seasonName);
}
