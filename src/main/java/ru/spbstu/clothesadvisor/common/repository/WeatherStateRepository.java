package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.spbstu.clothesadvisor.common.entity.WeatherState;
import ru.spbstu.clothesadvisor.common.entity.PromptState;
import ru.spbstu.clothesadvisor.common.entity.UserActivity;

import java.util.List;
import java.util.Optional;

public interface WeatherStateRepository extends JpaRepository<WeatherState, Long> {
    Optional<WeatherState> findByNameOfStatus(String status);
}
