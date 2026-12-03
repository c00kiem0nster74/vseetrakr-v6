package com.chuangkevideo.bean;

import android.os.Parcel;
import android.os.Parcelable;
import androidx.annotation.Keep;

/**
 * Heat VOD's own Movie, field for field in its parcel order (decompiled
 * com.chuangkevideo.bean.Movie.writeToParcel), so Heat VOD can read it cleanly
 * for both movies and TV show episodes without "invalid Source -6" mismatches.
 */
@Keep
public class Movie implements Parcelable {
    public String contentId = "";
    public String casts = "";
    public String descriptionEn = "";
    public String duration = "";
    public String genre = "";
    public String imageBasePath = "";
    public String imageLargeScreen = "";
    public String imagePortraitSmall = "";
    public String releaseDate = "";
    public String titleEn = "";
    public int type;
    public int releaseYear;
    public int movieSourceType = 500;
    public String urls = "";
    public String vtts = "";
    public double scoreDouble;
    public long lut;
    public long playPosition;
    public int quality;
    public String seriesId = "";
    public int seasonIndex;
    public int episodeIndex;

    public Movie() {}

    protected Movie(Parcel in) {
        contentId = nonNull(in.readString());
        casts = nonNull(in.readString());
        descriptionEn = nonNull(in.readString());
        duration = nonNull(in.readString());
        genre = nonNull(in.readString());
        imageBasePath = nonNull(in.readString());
        imageLargeScreen = nonNull(in.readString());
        imagePortraitSmall = nonNull(in.readString());
        releaseDate = nonNull(in.readString());
        titleEn = nonNull(in.readString());
        type = in.readInt();
        releaseYear = in.readInt();
        movieSourceType = in.readInt();
        urls = nonNull(in.readString());
        vtts = nonNull(in.readString());
        scoreDouble = in.readDouble();
        lut = in.readLong();
        playPosition = in.readLong();
        quality = in.readInt();
        seriesId = nonNull(in.readString());
        seasonIndex = in.readInt();
        episodeIndex = in.readInt();
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel p, int flags) {
        p.writeString(nonNull(contentId));
        p.writeString(nonNull(casts));
        p.writeString(nonNull(descriptionEn));
        p.writeString(nonNull(duration));
        p.writeString(nonNull(genre));
        p.writeString(nonNull(imageBasePath));
        p.writeString(nonNull(imageLargeScreen));
        p.writeString(nonNull(imagePortraitSmall));
        p.writeString(nonNull(releaseDate));
        p.writeString(nonNull(titleEn));
        p.writeInt(type);
        p.writeInt(releaseYear);
        p.writeInt(movieSourceType);
        p.writeString(nonNull(urls));
        p.writeString(nonNull(vtts));
        p.writeDouble(scoreDouble);
        p.writeLong(lut);
        p.writeLong(playPosition);
        p.writeInt(quality);
        p.writeString(nonNull(seriesId));
        p.writeInt(seasonIndex);
        p.writeInt(episodeIndex);
    }

    public static final Creator<Movie> CREATOR = new Creator<Movie>() {
        @Override
        public Movie createFromParcel(Parcel in) {
            return new Movie(in);
        }

        @Override
        public Movie[] newArray(int n) {
            return new Movie[n];
        }
    };
}
