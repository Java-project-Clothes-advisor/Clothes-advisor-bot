package ru.spbstu.clothesadvisor.common.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "seasons")
public class Season {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "season_name", nullable = false, unique = true)
    private String seasonName;

    public Season() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getSeasonName() { return seasonName; }
    public void setSeasonName(String name) { this.seasonName = name; }
}
