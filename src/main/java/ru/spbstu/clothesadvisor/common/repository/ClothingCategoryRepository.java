package ru.spbstu.clothesadvisor.common.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.spbstu.clothesadvisor.common.entity.*;

import java.util.List;
import java.util.Optional;

public interface ClothingCategoryRepository extends JpaRepository<ClothingCategory, Long> {
    Optional<ClothingCategory> findByCategoryName(String name);
}
