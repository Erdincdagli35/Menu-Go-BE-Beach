package com.edsoft.ed.soft.service;

import com.edsoft.ed.soft.data.BeachMenu;
import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.repository.MenuRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BeachMenuServiceTest {
    @Mock private MenuRepository menuRepository;
    @InjectMocks private BeachMenuService service;
    private BeachMenuItems item;

    @BeforeEach
    void setUp() {
        item = new BeachMenuItems();
        item.setId(21L);
        item.setPrice(new BigDecimal("85.00"));
        item.setBeachCategory(BeachCategory.HotDrinks);
        item.setImageUrl("https://images.unsplash.com/photo-1780145968658-beedcf9e8119");
        item.setTranslations(new ArrayList<>(List.of(
                new MenuItemTranslation("TR", "Türk Kahvesi", "Geleneksel", item),
                new MenuItemTranslation("EN", "Turkish Coffee", "Traditional", item)
        )));
    }

    @Test
    void listAllUsesRequestedTranslationAndImageUrl() {
        when(menuRepository.findAll()).thenReturn(List.of(item));
        List<BeachMenu> result = service.listAll("EN");
        assertEquals(1, result.size());
        assertEquals("Turkish Coffee", result.get(0).getName());
        assertEquals("Traditional", result.get(0).getDescription());
        assertEquals(new BigDecimal("85.00"), result.get(0).getPrice());
        assertEquals(BeachCategory.HotDrinks, result.get(0).getCategory());
        assertEquals(item.getImageUrl(), result.get(0).getImageUrl());
    }

    @Test
    void listAllFallsBackToFirstTranslationWhenLanguageIsMissing() {
        when(menuRepository.findAll()).thenReturn(List.of(item));
        List<BeachMenu> result = service.listAll("DE");
        assertEquals("Türk Kahvesi", result.get(0).getName());
    }

    @Test
    void listAllHandlesItemsWithoutTranslations() {
        item.setTranslations(new ArrayList<>());
        when(menuRepository.findAll()).thenReturn(List.of(item));
        List<BeachMenu> result = service.listAll("TR");
        assertEquals("", result.get(0).getName());
        assertEquals("", result.get(0).getDescription());
    }

    @Test
    void saveSetsParentOnTranslationsAndPersistsItem() {
        when(menuRepository.save(any(BeachMenuItems.class))).thenAnswer(invocation -> invocation.getArgument(0));
        BeachMenuItems result = service.save(item);
        assertSame(item, result);
        assertSame(item, result.getTranslations().get(0).getMenuItem());
        assertFalse(result.isOutOfStock());
        verify(menuRepository).save(item);
    }

    @Test
    void saveRejectsNonHttpsImageUrl() {
        item.setImageUrl("http://example.com/image.jpg");
        assertThrows(IllegalArgumentException.class, () -> service.save(item));
        verify(menuRepository, never()).save(any());
    }

    @Test
    void updateReplacesPriceCategoryTranslationsAndImageUrl() {
        BeachMenuItems updated = new BeachMenuItems();
        updated.setPrice(new BigDecimal("99.00"));
        updated.setBeachCategory(BeachCategory.Snacks);
        updated.setImageUrl("https://images.unsplash.com/photo-1687573980156-c86ba19d29c6");
        updated.setTranslations(new ArrayList<>(List.of(
                new MenuItemTranslation("TR", "Yeni Ürün", "Açıklama", updated)
        )));
        when(menuRepository.findOneById(21L)).thenReturn(item);
        when(menuRepository.save(any(BeachMenuItems.class))).thenAnswer(invocation -> invocation.getArgument(0));
        BeachMenuItems result = service.update(21L, updated);
        assertEquals(new BigDecimal("99.00"), result.getPrice());
        assertEquals(BeachCategory.Snacks, result.getBeachCategory());
        assertEquals(updated.getImageUrl(), result.getImageUrl());
        assertEquals(1, result.getTranslations().size());
        assertEquals("Yeni Ürün", result.getTranslations().get(0).getName());
        assertSame(item, result.getTranslations().get(0).getMenuItem());
        verify(menuRepository).save(item);
    }

    @Test
    void updateRejectsNonHttpsImageUrl() {
        BeachMenuItems updated = new BeachMenuItems();
        updated.setImageUrl("javascript:alert(1)");
        when(menuRepository.findOneById(21L)).thenReturn(item);
        assertThrows(IllegalArgumentException.class, () -> service.update(21L, updated));
        verify(menuRepository, never()).save(any());
    }

    @Test
    void deleteDelegatesToRepository() {
        service.delete(21L);
        verify(menuRepository).deleteById(21L);
    }
}
