package ru.spbstu.clothesadvisor.handler;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Хранит состояние диалога для каждого Telegram chatId.
 *
 * нужна для многошаговых сценариев
 * вроде настройки профиля, ввода города или добавления вещи в гардероб.
 */
@Component
public class UserStateManager {

    private final ConcurrentHashMap<Long, UserState> states = new ConcurrentHashMap<>();
    // context хранит временные данные сценария: например, введённое название вещи до выбора сезона.
    private final ConcurrentHashMap<Long, Object> context = new ConcurrentHashMap<>();

    public UserState getState(long chatId) {
        return states.getOrDefault(chatId, UserState.IDLE);
    }

    public void setState(long chatId, UserState state) {
        states.put(chatId, state);
    }

    public void resetState(long chatId) {
        // При завершении сценария важно очищать context, иначе следующий сценарий может взять старые данные.
        states.put(chatId, UserState.IDLE);
        context.remove(chatId);
    }

    public void setContext(long chatId, Object value) {
        context.put(chatId, value);
    }

    @SuppressWarnings("unchecked")
    public <T> T getContext(long chatId) {
        return (T) context.get(chatId);
    }
}
