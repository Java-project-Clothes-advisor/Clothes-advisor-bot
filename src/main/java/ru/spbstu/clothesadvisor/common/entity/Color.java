package ru.spbstu.clothesadvisor.common.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "colors")
public class Color {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "color_name", nullable = false, unique = true)
    private String colorName;

    public Color() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getColorName() { return colorName; }
    public void setColorName(String name) { this.colorName = name; }
}
