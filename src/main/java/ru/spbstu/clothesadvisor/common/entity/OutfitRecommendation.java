package ru.spbstu.clothesadvisor.common.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "outfit_recommendations")
public class OutfitRecommendation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne
    @JoinColumn(name = "activity_id")
    private Activity activity;

    @Column(name = "weather_temp")
    private Double weatherTemp;

    @ManyToOne
    @JoinColumn(name = "weather_description_id")
    private WeatherState weatherDescription;

    @Column(name = "user_prompt", columnDefinition = "TEXT")
    private String userPrompt;

    @Column(name = "llm_response", columnDefinition = "TEXT")
    private String llmResponse;

    @ManyToOne
    @JoinColumn(name = "prompt_status_id")
    private PromptState promptStatus;

    @Column(name = "recommendation_date")
    private LocalDate recommendationDate;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @ManyToMany
    @JoinTable(
        name = "recommendation_items",
        joinColumns = @JoinColumn(name = "recommendation_id"),
        inverseJoinColumns = @JoinColumn(name = "wardrobe_item_id")
    )
    private List<WardrobeItem> items = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public OutfitRecommendation() {}

    public Long getId() { return id; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public Activity getActivity() { return activity; }
    public void setActivity(Activity activity) { this.activity = activity; }
    public Double getWeatherTemp() { return weatherTemp; }
    public void setWeatherTemp(Double weatherTemp) { this.weatherTemp = weatherTemp; }
    public WeatherState getWeatherDescription() { return weatherDescription; }
    public void setWeatherDescription(WeatherState weatherDescription) { this.weatherDescription = weatherDescription; }
    public String getUserPrompt() { return userPrompt; }
    public void setUserPrompt(String userPrompt) { this.userPrompt = userPrompt; }
    public String getLlmResponse() { return llmResponse; }
    public void setLlmResponse(String llmResponse) { this.llmResponse = llmResponse; }
    public PromptState getPromptStatus() { return promptStatus; }
    public void setPromptStatus(PromptState promptStatus) { this.promptStatus = promptStatus; }
    public LocalDate getRecommendationDate() { return recommendationDate; }
    public void setRecommendationDate(LocalDate recommendationDate) { this.recommendationDate = recommendationDate; }
    public List<WardrobeItem> getItems() { return items; }
    public void setItems(List<WardrobeItem> items) { this.items = items; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
