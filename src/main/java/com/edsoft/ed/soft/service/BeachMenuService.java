package com.edsoft.ed.soft.service;

import com.edsoft.ed.soft.data.BeachMenu;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.order.PreparationStation;
import com.edsoft.ed.soft.repository.MenuRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
public class BeachMenuService {

    @Autowired
    MenuRepository menuRepository;

    @Value("${telegram.bot-token:}")
    private String telegramToken;

    @Value("${telegram.chat-id:}")
    private String telegramChatId;

    public List<BeachMenu> listAll(String lang) {
        List<BeachMenuItems> items = menuRepository.findAll();
        return items.stream().map(item -> {
            MenuItemTranslation translation = item.getTranslations().stream()
                    .filter(t -> t.getLang().equalsIgnoreCase(lang))
                    .findFirst()
                    .orElseGet(() -> item.getTranslations().stream().findFirst().orElse(null));
            return new BeachMenu(
                    item.getId(),
                    translation != null ? translation.getName() : "",
                    translation != null ? translation.getDescription() : "",
                    item.getPrice(),
                    item.getBeachCategory(),
                    item.getImageUrl(),
                    item.getPreparationStation() == null ? PreparationStation.defaultFor(item.getBeachCategory()) : item.getPreparationStation(),
                    item.getUnitLabel()
            );
        }).toList();
    }

    public BeachMenuItems getById(Long id) {
        return menuRepository.findOneById(id);
    }

    public BeachMenuItems save(BeachMenuItems menuItem) {
        validateImageUrl(menuItem.getImageUrl());
        if (menuItem.getPreparationStation() == null) {
            menuItem.setPreparationStation(PreparationStation.defaultFor(menuItem.getBeachCategory()));
        }
        if (menuItem.getTranslations() != null) {
            menuItem.getTranslations().forEach(t -> t.setMenuItem(menuItem));
        }
        BeachMenuItems savedItem = menuRepository.save(menuItem);
        String mesaj = "🚀 Yeni Menü Öğesi Eklendi! \n" +
                "İsim: " + (savedItem.getTranslations().isEmpty() ? "İsimsiz" : savedItem.getTranslations().get(0).getName()) + "\n" +
                "Fiyat: " + savedItem.getPrice();
        sendTelegramNotification(mesaj);
        return savedItem;
    }

    public BeachMenuItems update(Long id, BeachMenuItems updatedItem) {
        validateImageUrl(updatedItem.getImageUrl());
        BeachMenuItems existing = getById(id);
        existing.setPrice(updatedItem.getPrice());
        existing.setUnitLabel(updatedItem.getUnitLabel());
        existing.setBeachCategory(updatedItem.getBeachCategory());
        existing.setPreparationStation(updatedItem.getPreparationStation() == null
                ? PreparationStation.defaultFor(updatedItem.getBeachCategory()) : updatedItem.getPreparationStation());
        if (updatedItem.getImageUrl() != null) {
            existing.setImageUrl(updatedItem.getImageUrl());
        }
        existing.getTranslations().clear();
        if (updatedItem.getTranslations() != null) {
            updatedItem.getTranslations().forEach(t -> {
                t.setMenuItem(existing);
                existing.getTranslations().add(t);
            });
        }
        return menuRepository.save(existing);
    }

    private void validateImageUrl(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank()) return;
        if (imageUrl.length() > 2048 || !imageUrl.startsWith("https://")) {
            throw new IllegalArgumentException("Product image URL must be a valid HTTPS URL (max 2048 characters).");
        }
    }

    public void delete(Long id) {
        menuRepository.deleteById(id);
    }

    private void sendTelegramNotification(String messageText) {
        if (telegramToken == null || telegramToken.isBlank()
                || telegramChatId == null || telegramChatId.isBlank()) return;
        Thread notificationThread = new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                String encodedMessage = URLEncoder.encode(messageText, StandardCharsets.UTF_8);
                String encodedChatId = URLEncoder.encode(telegramChatId, StandardCharsets.UTF_8);
                String urlString = String.format(
                        "https://api.telegram.org/bot%s/sendMessage?chat_id=%s&text=%s",
                        telegramToken, encodedChatId, encodedMessage
                );
                URL url = new URL(urlString);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.getResponseCode();
            } catch (Exception e) {
                System.err.println("Telegram notification failed: " + e.getClass().getSimpleName());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "telegram-notification");
        notificationThread.setDaemon(true);
        notificationThread.start();
    }
}
