package com.tahelaev.tahelaev.repository;

import com.tahelaev.tahelaev.domain.Medicine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MedicineRepository extends JpaRepository<Medicine, UUID> {
    Optional<Medicine> findByName(String name);

    List<Medicine> findByNameIn(Collection<String> names);

    List<Medicine> findAllByOrderByNameAsc();
}
