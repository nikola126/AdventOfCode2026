package com.example.scraper.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "image_data")
@Getter
@Setter
@NoArgsConstructor
public class ImageDataEntity {

    @Id
    @Column(name = "image_id")
    private Long imageId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "image_id")
    private ImageEntity image;

    @Column(nullable = false)
    private byte[] data;
}
