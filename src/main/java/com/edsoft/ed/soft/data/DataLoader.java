package com.edsoft.ed.soft.data;

import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.repository.MenuRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DataLoader {

    private static final Map<String, String> PRODUCT_IMAGES = Map.ofEntries(
            Map.entry("Çay", "https://images.pexels.com/photos/35386135/pexels-photo-35386135.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Türk Kahvesi", "https://images.pexels.com/photos/30571885/pexels-photo-30571885.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Nescafe", "https://www.nescafe.com/no/sites/default/files/2023-11/SBU_Nescafe_Product-Desc_Desktop-Mobile_Classic-2_205210398_1680by1240px_220606_1.jpg"),
            Map.entry("Küçük Su", "https://images.pexels.com/photos/9550784/pexels-photo-9550784.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Büyük Su", "https://images.pexels.com/photos/25216812/pexels-photo-25216812.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Soğuk Kahve Çeşitleri", "https://images.pexels.com/photos/35633449/pexels-photo-35633449.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Soda", "https://images.pexels.com/photos/4222707/pexels-photo-4222707.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Ayran", "https://images.pexels.com/photos/18142603/pexels-photo-18142603.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Soğuk İçecekler", "https://images.pexels.com/photos/37617226/pexels-photo-37617226.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Ev Yapımı Limonata", "https://images.pexels.com/photos/25328043/pexels-photo-25328043.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Red Bull", "https://www.myamericanshop.be/cdn/shop/files/red-bull-energy-drink-original-90162602-1144822501.png?v=1741298347"),
            Map.entry("Tuborg", "https://app.trolleymate.co.uk/store_items/16451778675927e5aa29008e3a4f33b9f894fa3b172f7.jpg"),
            Map.entry("Carlsberg", "https://static.ab.gr/medias/sys_master/products/h3f/hc6/10154502717470.jpg"),
            Map.entry("Sol", "https://camperdowncellars.com.au/cdn/shop/products/SolCerveza_2048x.png?v=1679959978"),
            Map.entry("Kaşarlı Tost", "https://images.pexels.com/photos/14773001/pexels-photo-14773001.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Karışık Tost", "https://images.pexels.com/photos/5836767/pexels-photo-5836767.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Gözleme Çeşitleri", "https://images.pexels.com/photos/14777154/pexels-photo-14777154.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Hamburger", "https://images.pexels.com/photos/3219609/pexels-photo-3219609.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Cheese Hamburger", "https://images.pexels.com/photos/7764699/pexels-photo-7764699.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Patates", "https://images.pexels.com/photos/5378423/pexels-photo-5378423.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Sigara Böreği", "https://images.pexels.com/photos/38356213/pexels-photo-38356213.jpeg?auto=compress&cs=tinysrgb&w=900"),
            Map.entry("Bira Tabağı", "https://images.pexels.com/photos/33929953/pexels-photo-33929953.jpeg?auto=compress&cs=tinysrgb&w=900")
    );

    private static final java.util.Set<String> LEGACY_BRANDED_IMAGE_URLS = java.util.Set.of(
            "https://images.pexels.com/photos/17423286/pexels-photo-17423286.jpeg?auto=compress&cs=tinysrgb&w=900",
            "https://images.pexels.com/photos/7421851/pexels-photo-7421851.jpeg?auto=compress&cs=tinysrgb&w=900",
            "https://images.pexels.com/photos/4336734/pexels-photo-4336734.jpeg?auto=compress&cs=tinysrgb&w=900",
            "https://images.pexels.com/photos/4955258/pexels-photo-4955258.jpeg?auto=compress&cs=tinysrgb&w=900"
    );

    @Autowired
    public MenuRepository itemRepository;

    @Bean
    public CommandLineRunner seed() {
        return args -> {
            if (itemRepository.count() == 0) {
                List<BeachMenuItems> items = List.of(
                        createItem("Çay", "Demleme siyah çay", "Tea", "Brewed black tea", "50", BeachCategory.HotDrinks),
                        createItem("Türk Kahvesi", "Klasik Türk kahvesi", "Turkish Coffee", "Traditional Turkish coffee", "100", BeachCategory.HotDrinks),
                        createItem("Nescafe", "Hazır granül kahve", "Nescafe", "Instant granulated coffee", "150", BeachCategory.HotDrinks),
                        createItem("Küçük Su", "330 ml su", "Small Water", "330 ml bottled water", "50", BeachCategory.HotDrinks),
                        createItem("Büyük Su", "1 lt su", "Large Water", "1 liter bottled water", "100", BeachCategory.HotDrinks),
                        createItem("Soğuk Kahve Çeşitleri", "Buzlu kahve çeşitleri", "Iced Coffee Varieties", "Cold coffee drinks with ice", "200", BeachCategory.ColdDrinks),
                        createItem("Soda", "Doğal maden suyu", "Soda", "Sparkling mineral water", "100", BeachCategory.ColdDrinks),
                        createItem("Ayran", "Yoğurttan yapılan geleneksel içecek", "Ayran", "Traditional yogurt-based beverage", "100", BeachCategory.ColdDrinks),
                        createItem("Soğuk İçecekler", "Soğuk içecek çeşitleri", "Cold Drinks", "Cold drink varieties", "150", BeachCategory.ColdDrinks),
                        createItem("Ev Yapımı Limonata", "Taze sıkılmış limonlu içecek", "Homemade Lemonade", "Freshly squeezed lemon drink", "100", BeachCategory.ColdDrinks),
                        createItem("Red Bull", "Enerji içeceği", "Red Bull", "Energy drink", "150", BeachCategory.ColdDrinks),
                        createItem("Tuborg", "Şişe bira (50cl)", "Tuborg", "Bottled beer (50cl)", "250", BeachCategory.Beer),
                        createItem("Carlsberg", "Şişe bira (50cl)", "Carlsberg", "Bottled beer (50cl)", "250", BeachCategory.Beer),
                        createItem("Sol", "Meksika usulü bira (33cl)", "Sol", "Mexican-style ale beer (33cl)", "250", BeachCategory.Beer),
                        createItem("Kaşarlı Tost", "Kaşar peyniri ile hazırlanan sıcak sandviç", "Toast with Cheese", "Hot sandwich with melted cheese", "200", BeachCategory.Sandawichs),
                        createItem("Karışık Tost", "Sucuk, salam ve kaşar içeren sandviç", "Mixed Toast", "Hot sandwich with sausage, salami and cheese", "300", BeachCategory.Sandawichs),
                        createItem("Gözleme Çeşitleri", "Peynirli, patatesli, ıspanaklı gözlemeler", "Stuffed Flatbreads", "Varieties filled with cheese, potato, or spinach", "300", BeachCategory.Snacks),
                        createItem("Hamburger", "Izgara köfte ile klasik hamburger", "Hamburger", "Grilled beef patty in bun", "450", BeachCategory.Burgers),
                        createItem("Cheese Hamburger", "Cheddar peynirli hamburger", "Cheeseburger", "Hamburger with melted cheddar", "500", BeachCategory.Burgers),
                        createItem("Patates", "Kızartılmış patates", "French Fries", "Deep-fried potato sticks", "200", BeachCategory.Snacks),
                        createItem("Sigara Böreği", "Peynirli ince yufka böreği", "Cigar Pastry", "Fried pastry filled with cheese", "200", BeachCategory.Snacks),
                        createItem("Bira Tabağı", "Patates, çerez, kızartmalardan oluşan tabak", "Beer Plate", "Mixed snacks plate for beer", "400", BeachCategory.Snacks)
                );

                itemRepository.saveAll(items);
            }

            applyDefaultImagesToExistingItems();
        };
    }

    private String unitFor(String name) {
        if (name == null || name.isBlank()) return "adet";
        return switch (name) {
            case "Çay", "Nescafe", "Ev Yapımı Limonata", "Soğuk Kahve Çeşitleri" -> "bardak";
            case "Türk Kahvesi" -> "fincan";
            case "Küçük Su", "Büyük Su", "Soda", "Ayran", "Tuborg", "Carlsberg", "Sol" -> "şişe";
            case "Red Bull" -> "kutu";
            case "Gözleme Çeşitleri", "Patates", "Sigara Böreği", "Bira Tabağı" -> "porsiyon";
            default -> "adet";
        };
    }

    private void applyDefaultImagesToExistingItems() {
        List<BeachMenuItems> existingItems = itemRepository.findAllWithTranslations();
        existingItems.forEach(item -> {
            String turkishName = item.getTranslations().stream()
                    .filter(translation -> "TR".equals(translation.getLang()))
                    .map(MenuItemTranslation::getName)
                    .findFirst()
                    .orElse(null);

            if (item.getUnitLabel() == null || item.getUnitLabel().isBlank()) {
                item.setUnitLabel(unitFor(turkishName));
            }

            String defaultImageUrl = PRODUCT_IMAGES.get(turkishName);
            if (defaultImageUrl == null) {
                return;
            }

            // Backfill missing images and replace only the previous generic branded defaults.
            // Any image manually selected in the admin panel remains untouched.
            String currentImageUrl = item.getImageUrl();
            if (currentImageUrl == null || currentImageUrl.isBlank()
                    || LEGACY_BRANDED_IMAGE_URLS.contains(currentImageUrl)) {
                item.setImageUrl(defaultImageUrl);
            }
        });

        itemRepository.saveAll(existingItems);
    }

    private BeachMenuItems createItem(
            String trName,
            String trDesc,
            String enName,
            String enDesc,
            String price,
            BeachCategory category
    ) {
        BeachMenuItems item = new BeachMenuItems();
        item.setPrice(new BigDecimal(price));
        item.setBeachCategory(category);
        item.setUnitLabel(unitFor(trName));

        item.getTranslations().add(new MenuItemTranslation("TR", trName, trDesc, item));
        item.getTranslations().add(new MenuItemTranslation("EN", enName, enDesc, item));

        return item;
    }
}