package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.spbstu.clothesadvisor.common.entity.*;

import java.util.Optional;

public interface ActivityRepository extends JpaRepository<Activity, Long> {
    Optional<Activity> findByActivityName(String activityName);
}
