package com.edsoft.ed.soft.repository;

import com.edsoft.ed.soft.model.BeachMenuItems;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public interface MenuRepository extends JpaRepository<BeachMenuItems, Long> {
    BeachMenuItems findOneById(Long id);

    @Query("SELECT DISTINCT item FROM BeachMenuItems item LEFT JOIN FETCH item.translations")
    List<BeachMenuItems> findAllWithTranslations();
}
