package com.edsoft.ed.soft.service;

import com.edsoft.ed.soft.data.BeachMenu;
import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.repository.MenuRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BeachMenuServiceTest {

    @Mock
    private MenuRepository menuRepository;

    @InjectMocks
    private BeachMenuService menuService;

    @Test
    void listAllReturnsRequestedLanguageTranslation() {
        BeachMenuItems item = menuItem(
                translation("TR", "Türk Kahvesi", "Geleneksel kahve"),
                translation("EN", "Turkish Coffee", "Traditional coffee")
        );
        when(menuRepository.findAll()).thenReturn(List.of(item));

        List<BeachMenu> result = menuService.listAll("EN");

        assertEquals(1, result.size());
        assertEquals("Turkish Coffee", result.get(0).getName());
        assertEquals("Traditional coffee", result.get(0).getDescription());
        assertEquals(new BigDecimal("120.00"), result.get(0).getPrice());
        assertEquals(BeachCategory.HotDrinks, result.get(0).getCategory());
    }

    @Test
    void listAllFallsBackToFirstTranslationWhenLanguageIsMissing() {
        BeachMenuItems item = menuItem(
                translation("TR", "Limonata", "Taze limon")
        );
        when(menuRepository.findAll()).thenReturn(List.of(item));

        List<BeachMenu> result = menuService.listAll("DE");

        assertEquals("Limonata", result.get(0).getName());
        assertEquals("Taze limon", result.get(0).getDescription());
    }

    @Test
    void listAllHandlesItemsWithoutTranslations() {
        BeachMenuItems item = new BeachMenuItems(
                7L, new BigDecimal("75.00"), new ArrayList<>(), BeachCategory.ColdDrinks
        );
        when(menuRepository.findAll()).thenReturn(List.of(item));

        List<BeachMenu> result = menuService.listAll("TR");

        assertEquals(1, result.size());
        assertEquals("", result.get(0).getName());
        assertEquals("", result.get(0).getDescription());
    }

    @Test
    void getByIdDelegatesToRepository() {
        BeachMenuItems item = menuItem(translation("TR", "Çay", "Demleme çay"));
        when(menuRepository.findOneById(11L)).thenReturn(item);

        assertSame(item, menuService.getById(11L));
        verify(menuRepository).findOneById(11L);
    }

    @Test
    void deleteDelegatesToRepository() {
        menuService.delete(12L);

        verify(menuRepository).deleteById(12L);
    }

    private static BeachMenuItems menuItem(MenuItemTranslation... translations) {
        BeachMenuItems item = new BeachMenuItems(
                1L,
                new BigDecimal("120.00"),
                new ArrayList<>(List.of(translations)),
                BeachCategory.HotDrinks
        );
        item.getTranslations().forEach(translation -> translation.setMenuItem(item));
        return item;
    }

    private static MenuItemTranslation translation(String lang, String name, String description) {
        return new MenuItemTranslation(lang, name, description, null);
    }
}
