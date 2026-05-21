package ru.spbstu.clothesadvisor.common.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "user_activities")
public class UserActivity {

    @EmbeddedId
    private UserActivityId id;

    @ManyToOne
    @MapsId("chatId")
    @JoinColumn(name = "chat_id")
    private User user;

    @ManyToOne
    @MapsId("activityId")
    @JoinColumn(name = "activity_id")
    private Activity activity;

    public UserActivity() {}

    public UserActivity(User user, Activity activity) {
        this.user = user;
        this.activity = activity;
        this.id = new UserActivityId(user.getChatId(), activity.getId());
    }

    public UserActivityId getId() { return id; }
    public User getUser() { return user; }
    public Activity getActivity() { return activity; }

    @Embeddable
    public static class UserActivityId implements java.io.Serializable {
        @Column(name = "chat_id")
        private Long chatId;

        @Column(name = "activity_id")
        private Long activityId;

        public UserActivityId() {}

        public UserActivityId(Long chatId, Long activityId) {
            this.chatId = chatId;
            this.activityId = activityId;
        }

        public Long getChatId() { return chatId; }
        public Long getActivityId() { return activityId; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof UserActivityId that)) return false;
            return java.util.Objects.equals(chatId, that.chatId) &&
                   java.util.Objects.equals(activityId, that.activityId);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(chatId, activityId);
        }
    }
}
