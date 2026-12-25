export type TimeMood = "morning" | "midday" | "dusk" | "evening";
export type EditionCode = "1023" | "1201";
export type CityCode = "HN" | "HCM";

export interface CityWeather {
  temperatureC: number;
  weatherCode: number;
}

export interface AdaptiveMood {
  timeMood: TimeMood;
  editionCode: EditionCode;
  source: "weather" | "time";
  reason: string;
}

export const CITY_COORDS: Record<CityCode, { lat: number; lon: number; label: string }> = {
  HN: { lat: 21.0285, lon: 105.8542, label: "Hà Nội" },
  HCM: { lat: 10.8231, lon: 106.6297, label: "TP.HCM" },
};

const COOL_MAX_C = 22;
const WARM_MIN_C = 24;
const WEATHER_TIMEOUT_MS = 4000;

export function resolveTimeMood(hour: number): TimeMood {
  const h = ((hour % 24) + 24) % 24;
  if (h >= 5 && h < 11) return "morning";
  if (h >= 11 && h < 16) return "midday";
  if (h >= 16 && h < 19) return "dusk";
  return "evening";
}

const TIME_EDITION: Record<TimeMood, EditionCode> = {
  morning: "1023",
  midday: "1023",
  dusk: "1201",
  evening: "1201",
};

export function resolveAdaptiveMood(hour: number, weather?: CityWeather | null): AdaptiveMood {
  const timeMood = resolveTimeMood(hour);
  if (weather) {
    const code = weather.weatherCode;
    if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82) || (code >= 95 && code <= 99)) {
      return { timeMood, editionCode: "1201", source: "weather", reason: "rain" };
    }
    if (weather.temperatureC <= COOL_MAX_C) {
      return { timeMood, editionCode: "1201", source: "weather", reason: "cool" };
    }
    if (weather.temperatureC >= WARM_MIN_C) {
      return { timeMood, editionCode: "1023", source: "weather", reason: "warm" };
    }
  }
  return {
    timeMood,
    editionCode: TIME_EDITION[timeMood],
    source: "time",
    reason: timeMood,
  };
}

export function parseOpenMeteoWeather(payload: unknown): CityWeather {
  if (!payload || typeof payload !== "object" || !("current" in payload)) {
    throw new Error("Dữ liệu thời tiết không hợp lệ");
  }
  const current = payload.current;
  if (!current || typeof current !== "object") {
    throw new Error("Dữ liệu thời tiết không hợp lệ");
  }
  if (!("temperature_2m" in current) || !("weather_code" in current)) {
    throw new Error("Dữ liệu thời tiết không hợp lệ");
  }
  const { temperature_2m: temperatureC, weather_code: weatherCode } = current;
  if (
    typeof temperatureC !== "number" ||
    !Number.isFinite(temperatureC) ||
    typeof weatherCode !== "number" ||
    !Number.isFinite(weatherCode)
  ) {
    throw new Error("Dữ liệu thời tiết không hợp lệ");
  }
  return { temperatureC, weatherCode };
}

export async function fetchCityWeather(city: CityCode): Promise<CityWeather> {
  const { lat, lon } = CITY_COORDS[city];
  const url = `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}&current=temperature_2m,weather_code&timezone=Asia%2FHo_Chi_Minh`;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), WEATHER_TIMEOUT_MS);
  try {
    const res = await fetch(url, { signal: controller.signal });
    if (!res.ok) {
      throw new Error(`Không lấy được thời tiết (HTTP ${res.status})`);
    }
    return parseOpenMeteoWeather(await res.json());
  } catch (err) {
    if (err instanceof Error && err.name === "AbortError") {
      throw new Error("Hết thời gian chờ dữ liệu thời tiết");
    }
    throw err;
  } finally {
    clearTimeout(timer);
  }
}
