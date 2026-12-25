import React, { useMemo, useState } from "react";
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from "react-native";
import { useRouter } from "expo-router";
import {
  CITY_COORDS,
  fetchCityWeather,
  resolveAdaptiveMood,
  type CityCode,
  type CityWeather,
  type TimeMood,
} from "@/features/catalog/weatherMood";
import { useFilterStore } from "@/features/catalog";
import { colors, fontFamilies } from "@/theme";

const TIME_COPY: Record<TimeMood, string> = {
  morning: "Khí chất buổi sáng",
  midday: "Khí chất giữa ngày",
  dusk: "Khí chất chiều tà",
  evening: "Khí chất buổi tối",
};

const CITIES: CityCode[] = ["HN", "HCM"];

export function WeatherMoodStrip() {
  const router = useRouter();
  const { setFilter, resetFilters } = useFilterStore();
  const [activeCity, setActiveCity] = useState<CityCode | null>(null);
  const [weather, setWeather] = useState<CityWeather | null>(null);
  const [loadingCity, setLoadingCity] = useState<CityCode | null>(null);
  const [error, setError] = useState<string | null>(null);

  const hour = useMemo(() => new Date().getHours(), []);
  const mood = resolveAdaptiveMood(hour, weather);

  const loadCity = async (city: CityCode) => {
    if (loadingCity) return;
    setActiveCity(city);
    setLoadingCity(city);
    setError(null);
    try {
      setWeather(await fetchCityWeather(city));
    } catch (err) {
      setWeather(null);
      setError(err instanceof Error ? err.message : "Không lấy được thời tiết");
    } finally {
      setLoadingCity(null);
    }
  };

  const openEdition = () => {
    resetFilters();
    setFilter({ editionCode: mood.editionCode });
    router.push("/search");
  };

  const editionLabel = mood.editionCode === "1023" ? "1023 · MY SELECT" : "1201 · HOLIDAY";

  return (
    <View style={styles.card}>
      <View style={{ gap: 4 }}>
        <Text style={styles.eyebrow}>SNIDEL · THỜI TIẾT & KHÍ CHẤT</Text>
        <Text style={styles.title}>
          {TIME_COPY[mood.timeMood]} · {editionLabel}
        </Text>
        <Text style={styles.subtitle}>
          {mood.source === "weather" && activeCity
            ? `${CITY_COORDS[activeCity].label} ${Math.round(weather?.temperatureC ?? 0)}°C · Gợi ý bộ sưu tập ${mood.editionCode}`
            : `Gợi ý theo khung giờ · Bộ sưu tập ${mood.editionCode}`}
        </Text>
      </View>

      <View style={styles.row}>
        {CITIES.map((city) => {
          const selected = activeCity === city;
          const loading = loadingCity === city;
          return (
            <Pressable
              key={city}
              accessibilityRole="button"
              accessibilityLabel={`Xem thời tiết ${CITY_COORDS[city].label}`}
              accessibilityState={{ selected }}
              onPress={() => void loadCity(city)}
              style={[styles.chip, selected && styles.chipSelected]}
            >
              {loading ? (
                <ActivityIndicator size="small" color={colors.mocha} />
              ) : (
                <Text style={[styles.chipText, selected && styles.chipTextSelected]}>
                  {CITY_COORDS[city].label}
                </Text>
              )}
            </Pressable>
          );
        })}

        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Xem bộ sưu tập ${editionLabel}`}
          onPress={openEdition}
          style={styles.cta}
        >
          <Text style={styles.ctaText}>Xem {mood.editionCode}</Text>
        </Pressable>
      </View>

      {error ? <Text style={styles.error}>{error}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    marginHorizontal: 16,
    marginTop: 20,
    padding: 16,
    borderRadius: 20,
    backgroundColor: colors.cream,
    borderWidth: 1,
    borderColor: colors.greige,
    gap: 12,
  },
  eyebrow: {
    fontFamily: fontFamilies.sansMedium,
    fontSize: 10,
    letterSpacing: 1.8,
    color: colors.mocha,
  },
  title: {
    fontFamily: fontFamilies.displaySemiBold,
    fontSize: 18,
    lineHeight: 24,
    color: colors.charcoal,
  },
  subtitle: {
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    lineHeight: 16,
    color: colors.mocha,
  },
  row: {
    flexDirection: "row",
    alignItems: "center",
    gap: 8,
  },
  chip: {
    minHeight: 34,
    minWidth: 72,
    paddingHorizontal: 12,
    borderRadius: 9999,
    borderWidth: 1,
    borderColor: colors.greige,
    backgroundColor: colors.ivory,
    alignItems: "center",
    justifyContent: "center",
  },
  chipSelected: {
    borderColor: colors.mocha,
  },
  chipText: {
    fontFamily: fontFamilies.sansMedium,
    fontSize: 11,
    color: colors.mocha,
  },
  chipTextSelected: {
    color: colors.charcoal,
  },
  cta: {
    marginLeft: "auto",
    minHeight: 34,
    paddingHorizontal: 14,
    borderRadius: 9999,
    backgroundColor: colors.charcoal,
    alignItems: "center",
    justifyContent: "center",
  },
  ctaText: {
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 11,
    color: colors.ivory,
  },
  error: {
    fontFamily: fontFamilies.sansRegular,
    fontSize: 11,
    color: colors.error,
  },
});
