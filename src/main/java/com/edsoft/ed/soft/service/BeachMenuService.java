package com.edsoft.ed.soft.service;

import com.edsoft.ed.soft.data.BeachMenu;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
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

        return items.stream()
                .map(item -> {
                    MenuItemTranslation translation = item.getTranslations().stream()
                            .filter(t -> t.getLang().equalsIgnoreCase(lang))
                            .findFirst()
                            .orElseGet(() ->
                                    item.getTranslations().stream().findFirst().orElse(null)
                            );

                    return new BeachMenu(
                            item.getId(),
                            translation != null ? translation.getName() : "",
                            translation != null ? translation.getDescription() : "",
                            item.getPrice(),
                            item.getBeachCategory()
                    );
                })
                .toList();
    }

    public BeachMenuItems getById(Long id) {
        return menuRepository.findOneById(id);
    }

    // CREATE işlemi burada yapılıyor
    public BeachMenuItems save(BeachMenuItems menuItem) {
        if (menuItem.getTranslations() != null) {
            menuItem.getTranslations().forEach(t -> t.setMenuItem(menuItem));
        }
        
        BeachMenuItems savedItem = menuRepository.save(menuItem);

        // Kayıt başarılı olduktan sonra bildirim gönderiyoruz
        String mesaj = "🚀 Yeni Menü Öğesi Eklendi! \n" +
                       "İsim: " + (savedItem.getTranslations().isEmpty() ? "İsimsiz" : savedItem.getTranslations().get(0).getName()) + "\n" +
                       "Fiyat: " + savedItem.getPrice();
        
        sendTelegramNotification(mesaj);

        return savedItem;
    }

    public BeachMenuItems update(Long id, BeachMenuItems updatedItem) {
        BeachMenuItems existing = getById(id);

        existing.setPrice(updatedItem.getPrice());
        existing.setBeachCategory(updatedItem.getBeachCategory());

        existing.getTranslations().clear();

        if (updatedItem.getTranslations() != null) {
            updatedItem.getTranslations().forEach(t -> {
                t.setMenuItem(existing);
                existing.getTranslations().add(t);
            });
        }

        return menuRepository.save(existing);
    }

    public void delete(Long id) {
        menuRepository.deleteById(id);
    }

    // Telegram'a istek atan yardımcı metod
    private void sendTelegramNotification(String messageText) {
        // Telegram is optional: the app must remain usable when credentials are not configured.
        if (telegramToken == null || telegramToken.isBlank()
                || telegramChatId == null || telegramChatId.isBlank()) {
            return;
        }

        // Keep the existing asynchronous notification behavior.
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
                // Never log the request URL or credentials.
                System.err.println("Telegram notification failed: " + e.getClass().getSimpleName());
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }, "telegram-notification");
        notificationThread.setDaemon(true);
        notificationThread.start();
    }
}
