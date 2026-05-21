package ru.spbstu.clothesadvisor.user;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.spbstu.clothesadvisor.common.entity.OutfitRecommendation;
import ru.spbstu.clothesadvisor.common.entity.WardrobeItem;
import ru.spbstu.clothesadvisor.common.repository.OutfitRecommendationRepository;
import ru.spbstu.clothesadvisor.common.repository.UserActivityRepository;
import ru.spbstu.clothesadvisor.common.repository.UserProfileRepository;
import ru.spbstu.clothesadvisor.common.repository.UserRepository;
import ru.spbstu.clothesadvisor.common.repository.WardrobeItemRepository;

import java.util.List;

@Service
public class UserDeletionService {

    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final UserActivityRepository userActivityRepository;
    private final WardrobeItemRepository wardrobeItemRepository;
    private final OutfitRecommendationRepository outfitRecommendationRepository;

    public UserDeletionService(UserRepository userRepository,
                               UserProfileRepository userProfileRepository,
                               UserActivityRepository userActivityRepository,
                               WardrobeItemRepository wardrobeItemRepository,
                               OutfitRecommendationRepository outfitRecommendationRepository) {
        this.userRepository = userRepository;
        this.userProfileRepository = userProfileRepository;
        this.userActivityRepository = userActivityRepository;
        this.wardrobeItemRepository = wardrobeItemRepository;
        this.outfitRecommendationRepository = outfitRecommendationRepository;
    }

    @Transactional
    public DeletionResult deleteUserData(long chatId) {
        if (!userRepository.existsById(chatId)) {
            return new DeletionResult(false, 0, 0);
        }

        // Рекомендации и вещи удаляем явно, чтобы корректно очистить связующую таблицу recommendation_items.
        List<OutfitRecommendation> recommendations =
                outfitRecommendationRepository.findByUserChatIdOrderByCreatedAtDesc(chatId);
        List<WardrobeItem> wardrobeItems = wardrobeItemRepository.findByUserChatId(chatId);

        outfitRecommendationRepository.deleteAll(recommendations);
        outfitRecommendationRepository.flush();

        wardrobeItemRepository.deleteAll(wardrobeItems);
        wardrobeItemRepository.flush();

        userActivityRepository.deleteByUserChatId(chatId);
        userProfileRepository.findById(chatId).ifPresent(userProfileRepository::delete);
        // После зависимых данных можно удалить саму запись пользователя внутри бота.
        userRepository.deleteById(chatId);

        return new DeletionResult(true, recommendations.size(), wardrobeItems.size());
    }

    public record DeletionResult(boolean deleted, int deletedRecommendations, int deletedWardrobeItems) {}
}
