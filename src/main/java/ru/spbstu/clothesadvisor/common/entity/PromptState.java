package ru.spbstu.clothesadvisor.common.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "prompt_states")
public class PromptState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name_of_status", nullable = false, unique = true)
    private String nameOfStatus;

    public PromptState() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNameOfStatus() { return nameOfStatus; }
    public void setNameOfStatus(String nameOfStatus) { this.nameOfStatus = nameOfStatus; }
}
