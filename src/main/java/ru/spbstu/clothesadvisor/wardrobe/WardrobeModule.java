package ru.spbstu.clothesadvisor.wardrobe;

import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import ru.spbstu.clothesadvisor.common.entity.ClothingCategory;
import ru.spbstu.clothesadvisor.common.entity.Color;
import ru.spbstu.clothesadvisor.common.entity.Season;
import ru.spbstu.clothesadvisor.common.entity.User;
import ru.spbstu.clothesadvisor.common.entity.WardrobeItem;
import ru.spbstu.clothesadvisor.common.repository.ClothingCategoryRepository;
import ru.spbstu.clothesadvisor.common.repository.ColorRepository;
import ru.spbstu.clothesadvisor.common.repository.SeasonRepository;
import ru.spbstu.clothesadvisor.common.repository.UserRepository;
import ru.spbstu.clothesadvisor.common.repository.WardrobeItemRepository;
import ru.spbstu.clothesadvisor.handler.ClothesAdvisorBot;
import ru.spbstu.clothesadvisor.handler.UserState;
import ru.spbstu.clothesadvisor.handler.UserStateManager;

import java.util.ArrayList;
import java.util.List;

@Component
public class WardrobeModule {

    private static final int MAX_WARDROBE_SIZE = 100;

    // В callbackData передаём короткие коды: русские подписи легко превышают лимит Telegram в 64 байта.
    private static final List<ButtonOption> SEASONS = List.of(
            new ButtonOption("winter", "зима"),
            new ButtonOption("demi", "демисезон"),
            new ButtonOption("summer", "лето"),
            new ButtonOption("all", "все сезоны")
    );

    private static final List<ButtonOption> LAYER_CATEGORIES = List.of(
            new ButtonOption("outer", "верхняя одежда (третий слой)"),
            new ButtonOption("mid", "промежуточный слой (второй слой)"),
            new ButtonOption("base", "базовый слой (первый слой)"),
            new ButtonOption("bottom", "низ"),
            new ButtonOption("shoes", "обувь"),
            new ButtonOption("headwear", "головные уборы"),
            new ButtonOption("accessories", "аксессуары")
    );

    private final WardrobeItemRepository wardrobeItemRepository;
    private final ClothingCategoryRepository categoryRepository;
    private final ColorRepository colorRepository;
    private final SeasonRepository seasonRepository;
    private final UserRepository userRepository;
    private final UserStateManager stateManager;

    public WardrobeModule(WardrobeItemRepository wardrobeItemRepository,
                          ClothingCategoryRepository categoryRepository,
                          ColorRepository colorRepository,
                          SeasonRepository seasonRepository,
                          UserRepository userRepository,
                          UserStateManager stateManager) {
        this.wardrobeItemRepository = wardrobeItemRepository;
        this.categoryRepository = categoryRepository;
        this.colorRepository = colorRepository;
        this.seasonRepository = seasonRepository;
        this.userRepository = userRepository;
        this.stateManager = stateManager;
    }

    public void startAddItem(long chatId, ClothesAdvisorBot bot) {
        long count = wardrobeItemRepository.countActiveByUserChatId(chatId);
        if (count >= MAX_WARDROBE_SIZE) {
            // Ограничение дублируется в БД trigger-ом, но здесь пользователь получает понятное сообщение раньше.
            bot.sendText(chatId, "В вашем гардеробе уже 100 вещей. Чтобы добавить новую, сначала удалите что-то из гардероба.");
            return;
        }

        // Название, цвет, сезон и слой собираются постепенно, поэтому промежуточные значения лежат в context.
        stateManager.setState(chatId, UserState.AWAITING_WARDROBE_CATEGORY);
        stateManager.setContext(chatId, new WardrobeContext(null, null, null, null));
        bot.sendText(chatId, "Напишите название вещи самостоятельно. Например: юбка, хлопковая рубашка, кожаные ботинки.");
    }

    public void handleCategoryCallback(long chatId, String data, ClothesAdvisorBot bot) {
        // Оставлено для старых inline-сообщений, которые могли быть отправлены до смены сценария ввода вещи.
        String itemName = data.replace("category:", "");
        stateManager.setContext(chatId, new WardrobeContext(itemName, null, null, null));
        stateManager.setState(chatId, UserState.AWAITING_WARDROBE_COLOR);
        bot.sendText(chatId, "Теперь напишите цвет вещи.");
    }

    public void handleColorCallback(long chatId, String data, ClothesAdvisorBot bot) {
        // Оставлено для старых inline-сообщений, где цвет выбирался кнопкой, а не вводился текстом.
        String color = data.replace("color:", "");
        WardrobeContext ctx = stateManager.getContext(chatId);
        stateManager.setContext(chatId, new WardrobeContext(ctx.itemName(), color, null, null));
        stateManager.setState(chatId, UserState.AWAITING_WARDROBE_SEASON);
        sendSeasonKeyboard(chatId, bot);
    }

    public void handleSeasonCallback(long chatId, String data, ClothesAdvisorBot bot) {
        String season = resolveOptionLabel(SEASONS, data.replace("wardrobe_season:", "").replace("season:", ""));
        WardrobeContext ctx = stateManager.getContext(chatId);
        // После сезона нужен слой/категория, чтобы рекомендации могли собрать образ по частям.
        stateManager.setContext(chatId, new WardrobeContext(ctx.itemName(), ctx.color(), season, null));
        sendLayerCategoryKeyboard(chatId, bot);
    }

    public void handleLayerCategoryCallback(long chatId, String data, ClothesAdvisorBot bot) {
        String layerCategory = resolveOptionLabel(LAYER_CATEGORIES, data.replace("wardrobe_category:", ""));
        WardrobeContext ctx = stateManager.getContext(chatId);
        // Финальный callback завершает сценарий добавления вещи и сохраняет объект в БД.
        saveWardrobeItem(chatId, categoryWithLayer(ctx.itemName(), layerCategory), ctx.color(), ctx.season());
        stateManager.resetState(chatId);
        bot.sendText(chatId, String.format("Добавлено: *%s*, цвет: *%s*, сезон: *%s*, категория: *%s*",
                ctx.itemName(), ctx.color(), ctx.season(), layerCategory));
    }

    public void handleInput(long chatId, String text, ClothesAdvisorBot bot) {
        String value = text == null ? "" : text.trim();
        if (value.isBlank()) {
            bot.sendText(chatId, "Введите значение текстом.");
            return;
        }

        UserState state = stateManager.getState(chatId);
        if (state == UserState.AWAITING_WARDROBE_CATEGORY) {
            stateManager.setContext(chatId, new WardrobeContext(value, null, null, null));
            stateManager.setState(chatId, UserState.AWAITING_WARDROBE_COLOR);
            bot.sendText(chatId, "Теперь напишите цвет вещи. Например: красный, чёрный, бежевый.");
            return;
        }

        WardrobeContext ctx = stateManager.getContext(chatId);
        if (ctx == null || ctx.itemName() == null) {
            // Если context потерян после перезапуска приложения, сценарий безопасно начинается заново.
            stateManager.setState(chatId, UserState.AWAITING_WARDROBE_CATEGORY);
            stateManager.setContext(chatId, new WardrobeContext(null, null, null, null));
            bot.sendText(chatId, "Начнём заново. Напишите название вещи.");
            return;
        }

        if (state == UserState.AWAITING_WARDROBE_COLOR) {
            stateManager.setContext(chatId, new WardrobeContext(ctx.itemName(), value, null, null));
            stateManager.setState(chatId, UserState.AWAITING_WARDROBE_SEASON);
            sendSeasonKeyboard(chatId, bot);
            return;
        }

        if (state == UserState.AWAITING_WARDROBE_SEASON) {
            bot.sendText(chatId, "Выберите сезон кнопкой.");
            return;
        }

        if (state == UserState.AWAITING_WARDROBE_LAYER_CATEGORY) {
            bot.sendText(chatId, "Выберите категорию кнопкой.");
            return;
        }

        bot.sendText(chatId, "Сейчас бот не ожидает ввод вещи. Для добавления нажмите /addclothingelement.");
    }

    public void showWardrobe(long chatId, ClothesAdvisorBot bot) {
        List<WardrobeItem> items = wardrobeItemRepository.findActiveByUserChatId(chatId);
        if (items.isEmpty()) {
            bot.sendText(chatId, "Ваш гардероб пуст. Добавьте вещи командой /addclothingelement.");
            return;
        }

        StringBuilder sb = new StringBuilder("*Ваш гардероб* (" + items.size() + "/100):\n\n");
        for (int i = 0; i < items.size(); i++) {
            WardrobeItem item = items.get(i);
            sb.append(i + 1).append(". ")
                    .append(item.getCategory().getCategoryName()).append(" - ")
                    .append(item.getColor() != null ? item.getColor().getColorName() : "цвет не указан").append(", ")
                    .append(item.getSeason() != null ? item.getSeason().getSeasonName() : "сезон не указан")
                    .append("\n");
        }
        bot.sendText(chatId, sb.toString());
    }

    public void startDeleteItem(long chatId, ClothesAdvisorBot bot) {
        List<WardrobeItem> items = wardrobeItemRepository.findActiveByUserChatId(chatId);
        if (items.isEmpty()) {
            bot.sendText(chatId, "Гардероб пуст.");
            return;
        }

        stateManager.setState(chatId, UserState.AWAITING_DELETE_INDEX);
        stateManager.setContext(chatId, items);

        // В Telegram-клавиатуру выводим только первые 20 вещей, чтобы сообщение не стало слишком громоздким.
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        for (int i = 0; i < Math.min(items.size(), 20); i++) {
            WardrobeItem item = items.get(i);
            var btn = InlineKeyboardButton.builder()
                    .text((i + 1) + ". " + item.getCategory().getCategoryName())
                    .callbackData("delete:" + item.getId())
                    .build();
            rows.add(List.of(btn));
        }

        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text("Выберите вещь для удаления:")
                .replyMarkup(InlineKeyboardMarkup.builder().keyboard(rows).build())
                .build();
        try {
            bot.execute(msg);
        } catch (TelegramApiException e) {
            bot.sendText(chatId, "Ошибка при показе списка вещей.");
        }
    }

    public void handleDeleteCallback(long chatId, String data, ClothesAdvisorBot bot) {
        long itemId = Long.parseLong(data.replace("delete:", ""));
        wardrobeItemRepository.findById(itemId).ifPresent(item -> {
            // Для обычного удаления вещи используем soft delete, чтобы старые рекомендации не теряли связи.
            item.setDeleted(true);
            wardrobeItemRepository.save(item);
            bot.sendText(chatId, "Вещь удалена из гардероба.");
        });
        stateManager.resetState(chatId);
    }

    public void handleDeleteInput(long chatId, String text, ClothesAdvisorBot bot) {
        bot.sendText(chatId, "Пожалуйста, используйте кнопки для выбора вещи.");
    }

    public List<WardrobeItem> getActiveItems(long chatId) {
        return wardrobeItemRepository.findActiveByUserChatId(chatId);
    }

    private void saveWardrobeItem(long chatId, String categoryName, String colorName, String seasonName) {
        User user = userRepository.findByChatId(chatId).orElseThrow();

        // Пользователь вводит свои названия, поэтому справочники пополняются при первом использовании значения.
        ClothingCategory category = categoryRepository.findByCategoryName(categoryName)
                .orElseGet(() -> {
                    ClothingCategory c = new ClothingCategory();
                    c.setCategoryName(categoryName);
                    return categoryRepository.save(c);
                });

        Color color = colorRepository.findByColorName(colorName)
                .orElseGet(() -> {
                    Color c = new Color();
                    c.setColorName(colorName);
                    return colorRepository.save(c);
                });

        Season season = seasonRepository.findBySeasonName(seasonName)
                .orElseGet(() -> {
                    Season s = new Season();
                    s.setSeasonName(seasonName);
                    return seasonRepository.save(s);
                });

        WardrobeItem item = new WardrobeItem();
        item.setUser(user);
        item.setCategory(category);
        item.setColor(color);
        item.setSeason(season);
        wardrobeItemRepository.save(item);
    }

    private void sendSeasonKeyboard(long chatId, ClothesAdvisorBot bot) {
        List<List<InlineKeyboardButton>> rows = SEASONS.stream()
                .map(season -> List.of(InlineKeyboardButton.builder()
                        .text(season.label())
                        .callbackData("wardrobe_season:" + season.code())
                        .build()))
                .toList();

        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text("Выберите сезон:")
                .replyMarkup(InlineKeyboardMarkup.builder().keyboard(rows).build())
                .build();
        try {
            bot.execute(msg);
        } catch (TelegramApiException e) {
            bot.sendText(chatId, "Не удалось показать выбор сезона.");
        }
    }

    private void sendLayerCategoryKeyboard(long chatId, ClothesAdvisorBot bot) {
        List<List<InlineKeyboardButton>> rows = LAYER_CATEGORIES.stream()
                .map(category -> List.of(InlineKeyboardButton.builder()
                        .text(category.label())
                        .callbackData("wardrobe_category:" + category.code())
                        .build()))
                .toList();

        stateManager.setState(chatId, UserState.AWAITING_WARDROBE_LAYER_CATEGORY);
        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text("Выберите категорию, к которой относится вещь:")
                .replyMarkup(InlineKeyboardMarkup.builder().keyboard(rows).build())
                .build();
        try {
            bot.execute(msg);
        } catch (TelegramApiException e) {
            bot.sendText(chatId, "Не удалось показать выбор категории.");
        }
    }

    private String categoryWithLayer(String itemName, String layerCategory) {
        // Отдельного поля слоя в схеме нет, поэтому слой сохраняется в человекочитаемом названии категории.
        return itemName + " (" + layerCategory + ")";
    }

    private String resolveOptionLabel(List<ButtonOption> options, String codeOrLabel) {
        return options.stream()
                .filter(option -> option.code().equals(codeOrLabel) || option.label().equals(codeOrLabel))
                .map(ButtonOption::label)
                .findFirst()
                .orElse(codeOrLabel);
    }

    private record ButtonOption(String code, String label) {}

    private record WardrobeContext(String itemName, String color, String season, String layerCategory) {}
}
