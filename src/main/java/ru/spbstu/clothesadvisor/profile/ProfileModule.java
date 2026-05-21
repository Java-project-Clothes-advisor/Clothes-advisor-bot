package ru.spbstu.clothesadvisor.profile;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import ru.spbstu.clothesadvisor.common.entity.Activity;
import ru.spbstu.clothesadvisor.common.entity.User;
import ru.spbstu.clothesadvisor.common.entity.UserActivity;
import ru.spbstu.clothesadvisor.common.entity.UserProfile;
import ru.spbstu.clothesadvisor.common.repository.ActivityRepository;
import ru.spbstu.clothesadvisor.common.repository.UserActivityRepository;
import ru.spbstu.clothesadvisor.common.repository.UserProfileRepository;
import ru.spbstu.clothesadvisor.common.repository.UserRepository;
import ru.spbstu.clothesadvisor.handler.ClothesAdvisorBot;
import ru.spbstu.clothesadvisor.handler.UserState;
import ru.spbstu.clothesadvisor.handler.UserStateManager;

import java.util.List;

/**
 * Ведёт обязательную настройку профиля: пол и набор пользовательских активностей.
 */
@Component
public class ProfileModule {

    private final UserProfileRepository profileRepository;
    private final ActivityRepository activityRepository;
    private final UserActivityRepository userActivityRepository;
    private final UserRepository userRepository;
    private final UserStateManager stateManager;

    public ProfileModule(UserProfileRepository profileRepository,
                         ActivityRepository activityRepository,
                         UserActivityRepository userActivityRepository,
                         UserRepository userRepository,
                         UserStateManager stateManager) {
        this.profileRepository = profileRepository;
        this.activityRepository = activityRepository;
        this.userActivityRepository = userActivityRepository;
        this.userRepository = userRepository;
        this.stateManager = stateManager;
    }

    public void startProfileSetup(long chatId, ClothesAdvisorBot bot) {
        // Профиль начинается с пола, потому что он используется почти во всех промптах рекомендаций.
        stateManager.setState(chatId, UserState.AWAITING_GENDER);

        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text("*Настройка профиля*\n\nВыберите пол:")
                .parseMode("Markdown")
                .replyMarkup(genderKeyboard())
                .build();

        try {
            bot.execute(msg);
        } catch (TelegramApiException e) {
            bot.sendText(chatId, "Не удалось отправить сообщение настройки профиля.");
        }
    }

    @Transactional
    public void handleGenderCallback(long chatId, String data, ClothesAdvisorBot bot) {
        // В callback храним английский код, а пользователю показываем русский текст.
        String gender = switch (data.replace("gender:", "")) {
            case "male" -> "male";
            case "female" -> "female";
            default -> data.replace("gender:", "");
        };

        User user = userRepository.findById(chatId).orElseThrow();
        UserProfile profile = profileRepository.findByChatId(chatId)
                .orElseGet(() -> {
                    UserProfile p = new UserProfile();
                    p.setUser(user);
                    return p;
                });
        profile.setGender(gender);
        profileRepository.save(profile);

        // После выбора пола пользователь может выбрать несколько активностей.
        stateManager.setState(chatId, UserState.AWAITING_ACTIVITY);

        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text("Пол сохранён: *" + translateGender(gender) + "*\n\nВыберите одну или несколько активностей, затем нажмите *Готово*:")
                .parseMode("Markdown")
                .replyMarkup(activityKeyboard(chatId))
                .build();

        try {
            bot.execute(msg);
        } catch (TelegramApiException e) {
            bot.sendText(chatId, "Не удалось отправить выбор активностей.");
        }
    }

    @Transactional
    public void handleActivityCallback(long chatId, String data, ClothesAdvisorBot bot) {
        String activityName = switch (data.replace("activity:", "")) {
            case "office" -> "office";
            case "sport" -> "sport";
            case "walk" -> "walk";
            case "event" -> "event";
            default -> data.replace("activity:", "");
        };

        User user = userRepository.findById(chatId).orElseThrow();
        Activity activity = activityRepository.findByActivityName(activityName)
                .orElseGet(() -> {
                    Activity a = new Activity();
                    a.setActivityName(activityName);
                    return activityRepository.save(a);
                });

        boolean alreadyExists = userActivityRepository.findByUserChatId(chatId).stream()
                .anyMatch(ua -> ua.getActivity().getActivityName().equals(activityName));

        // Повторное нажатие на активность снимает выбор, поэтому пользователь может собрать список без отдельной кнопки удаления.
        String action;
        if (alreadyExists) {
            userActivityRepository.deleteByUserChatIdAndActivityActivityName(chatId, activityName);
            action = "removed";
        } else {
            userActivityRepository.save(new UserActivity(user, activity));
            action = "added";
        }

        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text("Активность " + translateAction(action) + ": *" + translateActivity(activityName) + "*\n\nВыбрано: *" + activityList(chatId) + "*\n\nМожно выбрать ещё активности или нажать *Готово*.")
                .parseMode("Markdown")
                .replyMarkup(activityKeyboard(chatId))
                .build();

        try {
            bot.execute(msg);
        } catch (TelegramApiException e) {
            bot.sendText(chatId, "Активность обновлена. Выберите ещё активности или нажмите Готово.");
        }
    }

    public void handleInput(long chatId, String text, ClothesAdvisorBot bot) {
        bot.sendText(chatId, "Пожалуйста, используйте кнопки для настройки профиля.");
    }

    public void finishSetup(long chatId, ClothesAdvisorBot bot) {
        UserProfile profile = profileRepository.findByChatId(chatId).orElse(null);
        if (profile == null || profile.getGender() == null || profile.getGender().isBlank()) {
            // Нельзя завершить профиль без пола: дальше бот не сможет собрать корректный profileSummary.
            stateManager.setState(chatId, UserState.AWAITING_GENDER);
            bot.sendText(chatId, "Сначала выберите пол. Используйте /profile.");
            return;
        }

        List<UserActivity> activities = userActivityRepository.findByUserChatId(chatId);
        if (activities.isEmpty()) {
            // Хотя бы одна активность нужна, чтобы перед рекомендацией было из чего выбрать сценарий.
            stateManager.setState(chatId, UserState.AWAITING_ACTIVITY);
            bot.sendText(chatId, "Выберите хотя бы одну активность, затем нажмите Готово.");
            return;
        }

        stateManager.resetState(chatId);

        String activityList = activities.stream()
                .map(ua -> ua.getActivity().getActivityName())
                .map(this::translateActivity)
                .reduce((a, b) -> a + ", " + b)
                .orElse("не указано");

        bot.sendText(chatId, """
                *Профиль сохранён!*
                
                Пол: %s
                Активности: %s
                
                *Доступные команды*
                /profile - изменить профиль
                /deleteprofile - удалить свой профиль в этом боте
                /sendlocation - указать город или отправить геопозицию
                /getweather - показать текущую погоду
                /addclothingelement - добавить вещь в гардероб
                /getwardrobe - показать гардероб
                /deleteclothingelement - удалить вещь
                /recommend - рекомендация без привязки к гардеробу
                /recommend today - рекомендация на сегодня
                /recommend tomorrow - рекомендация на завтра
                /recommend date ДД.ММ - рекомендация на дату
                /recommendwardrobe - образ из вашего гардероба
                /recommendshopping - совет по покупкам
                /history - история рекомендаций
                /ask вопрос - вопрос стилисту в свободной форме
                
                *Ограничения*
                В гардеробе может быть максимум 100 активных вещей.
                До заполнения профиля доступны только /start, /profile и /help.
                Для погоды нужен город или геопозиция.
                Точный прогноз погоды доступен только на ближайшие 5 дней. Для более дальних дат бот ориентируется примерно по сезону.
                Для советов стилиста и рекомендаций нужен доступ к GigaChat.
                """.formatted(translateGender(profile.getGender()), activityList));
    }

    public boolean isProfileComplete(long chatId) {
        UserProfile profile = profileRepository.findByChatId(chatId).orElse(null);
        if (profile == null || profile.getGender() == null || profile.getGender().isBlank()) {
            return false;
        }
        // Профиль считается готовым только после выбора пола и минимум одной активности.
        return !userActivityRepository.findByUserChatId(chatId).isEmpty();
    }

    public String getProfileSummary(long chatId) {
        // Эта строка напрямую попадает в промпт GigaChat, поэтому она должна быть короткой и понятной.
        UserProfile profile = profileRepository.findByChatId(chatId).orElse(null);
        List<UserActivity> activities = userActivityRepository.findByUserChatId(chatId);

        String gender = profile != null ? profile.getGender() : "not set";
        String activityList = activities.stream()
                .map(ua -> ua.getActivity().getActivityName())
                .map(this::translateActivity)
                .reduce((a, b) -> a + ", " + b)
                .orElse("не указано");

        return "Пол: " + translateGender(gender) + ", активности: " + activityList;
    }

    private InlineKeyboardMarkup genderKeyboard() {
        var male = InlineKeyboardButton.builder().text("Мужской").callbackData("gender:male").build();
        var female = InlineKeyboardButton.builder().text("Женский").callbackData("gender:female").build();
        return InlineKeyboardMarkup.builder().keyboardRow(List.of(male, female)).build();
    }

    private InlineKeyboardMarkup activityKeyboard(long chatId) {
        List<String> selected = userActivityRepository.findByUserChatId(chatId).stream()
                .map(ua -> ua.getActivity().getActivityName())
                .toList();

        var office = activityButton("Офис", "office", selected);
        var sport = activityButton("Спорт", "sport", selected);
        var walk = activityButton("Прогулка", "walk", selected);
        var event = activityButton("Мероприятие", "event", selected);
        var done = InlineKeyboardButton.builder().text("Готово").callbackData("profile_done").build();
        return InlineKeyboardMarkup.builder()
                .keyboardRow(List.of(office, sport))
                .keyboardRow(List.of(walk, event))
                .keyboardRow(List.of(done))
                .build();
    }

    private InlineKeyboardButton activityButton(String label, String value, List<String> selected) {
        // Метка [x] показывает текущее состояние выбора без отдельного сообщения со списком.
        String prefix = selected.contains(value) ? "[x] " : "";
        return InlineKeyboardButton.builder()
                .text(prefix + label)
                .callbackData("activity:" + value)
                .build();
    }

    private String activityList(long chatId) {
        return userActivityRepository.findByUserChatId(chatId).stream()
                .map(ua -> ua.getActivity().getActivityName())
                .map(this::translateActivity)
                .reduce((a, b) -> a + ", " + b)
                .orElse("ничего не выбрано");
    }

    public String translateActivity(String activity) {
        if (activity == null) {
            return "не указано";
        }
        return switch (activity) {
            case "office" -> "офис";
            case "sport" -> "спорт";
            case "walk" -> "прогулка";
            case "event" -> "мероприятие";
            default -> activity;
        };
    }

    private String translateGender(String gender) {
        if (gender == null) {
            return "не указано";
        }
        return switch (gender) {
            case "male" -> "мужской";
            case "female" -> "женский";
            default -> gender;
        };
    }

    private String translateAction(String action) {
        return "removed".equals(action) ? "убрана" : "добавлена";
    }
}
