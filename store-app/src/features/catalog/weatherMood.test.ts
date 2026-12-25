import {
  CITY_COORDS,
  fetchCityWeather,
  parseOpenMeteoWeather,
  resolveAdaptiveMood,
  resolveTimeMood,
  type CityWeather,
} from "./weatherMood";

describe("resolveTimeMood", () => {
  it("maps all 4 time buckets with boundary hours", () => {
    expect(resolveTimeMood(5)).toBe("morning");
    expect(resolveTimeMood(10)).toBe("morning");
    expect(resolveTimeMood(11)).toBe("midday");
    expect(resolveTimeMood(15)).toBe("midday");
    expect(resolveTimeMood(16)).toBe("dusk");
    expect(resolveTimeMood(18)).toBe("dusk");
    expect(resolveTimeMood(19)).toBe("evening");
    expect(resolveTimeMood(0)).toBe("evening");
    expect(resolveTimeMood(4)).toBe("evening");
    expect(resolveTimeMood(24)).toBe("evening");
  });
});

describe("resolveAdaptiveMood", () => {
  it("falls back to time-based edition without weather", () => {
    expect(resolveAdaptiveMood(8).editionCode).toBe("1023");
    expect(resolveAdaptiveMood(13).editionCode).toBe("1023");
    expect(resolveAdaptiveMood(17).editionCode).toBe("1201");
    expect(resolveAdaptiveMood(21).editionCode).toBe("1201");
    expect(resolveAdaptiveMood(13).source).toBe("time");
  });

  it("recommends 1201 for cool or rainy weather", () => {
    expect(resolveAdaptiveMood(13, { temperatureC: 18, weatherCode: 0 }).editionCode).toBe("1201");
    expect(resolveAdaptiveMood(13, { temperatureC: 22, weatherCode: 1 }).editionCode).toBe("1201");
    expect(resolveAdaptiveMood(8, { temperatureC: 30, weatherCode: 61 }).editionCode).toBe("1201");
    expect(resolveAdaptiveMood(8, { temperatureC: 30, weatherCode: 95 }).editionCode).toBe("1201");
    expect(resolveAdaptiveMood(8, { temperatureC: 30, weatherCode: 80 }).source).toBe("weather");
  });

  it("recommends 1023 for warm clear weather", () => {
    expect(resolveAdaptiveMood(21, { temperatureC: 28, weatherCode: 0 }).editionCode).toBe("1023");
    expect(resolveAdaptiveMood(21, { temperatureC: 24, weatherCode: 2 }).editionCode).toBe("1023");
    expect(resolveAdaptiveMood(21, { temperatureC: 28, weatherCode: 0 }).reason).toBe("warm");
  });

  it("uses time fallback for mild weather in 22–24C band", () => {
    expect(resolveAdaptiveMood(13, { temperatureC: 23, weatherCode: 2 })).toMatchObject({
      editionCode: "1023",
      source: "time",
    });
    expect(resolveAdaptiveMood(21, { temperatureC: 23, weatherCode: 2 })).toMatchObject({
      editionCode: "1201",
      source: "time",
    });
  });
});

describe("Open-Meteo weather", () => {
  const originalFetch = globalThis.fetch;

  afterEach(() => {
    globalThis.fetch = originalFetch;
    jest.restoreAllMocks();
  });

  it("parses current temperature and weather code", () => {
    expect(
      parseOpenMeteoWeather({ current: { temperature_2m: 27.4, weather_code: 1 } }),
    ).toEqual<CityWeather>({ temperatureC: 27.4, weatherCode: 1 });
    expect(() => parseOpenMeteoWeather({})).toThrow("Dữ liệu thời tiết không hợp lệ");
    expect(() =>
      parseOpenMeteoWeather({ current: { temperature_2m: "hot", weather_code: 1 } }),
    ).toThrow("Dữ liệu thời tiết không hợp lệ");
  });

  it("fetches HN and HCM coordinates and returns parsed weather", async () => {
    const fetchMock = jest.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ current: { temperature_2m: 26, weather_code: 2 } }),
    });
    globalThis.fetch = fetchMock as unknown as typeof fetch;

    await expect(fetchCityWeather("HN")).resolves.toEqual({ temperatureC: 26, weatherCode: 2 });
    expect(fetchMock.mock.calls[0][0]).toContain(`latitude=${CITY_COORDS.HN.lat}`);
    expect(fetchMock.mock.calls[0][0]).toContain(`longitude=${CITY_COORDS.HN.lon}`);
    expect(fetchMock.mock.calls[0][0]).toContain("api.open-meteo.com/v1/forecast");

    await fetchCityWeather("HCM");
    expect(fetchMock.mock.calls[1][0]).toContain(`latitude=${CITY_COORDS.HCM.lat}`);
    expect(fetchMock.mock.calls[1][0]).toContain(`longitude=${CITY_COORDS.HCM.lon}`);
  });

  it("propagates HTTP errors honestly", async () => {
    globalThis.fetch = jest.fn().mockResolvedValue({
      ok: false,
      status: 503,
      json: async () => ({}),
    }) as unknown as typeof fetch;
    await expect(fetchCityWeather("HN")).rejects.toThrow("HTTP 503");
  });

  it("aborts after 4s timeout and surfaces a timeout error", async () => {
    jest.useFakeTimers();
    try {
      globalThis.fetch = jest.fn((_url: string, init?: RequestInit) => {
        const { promise, reject } = Promise.withResolvers<Response>();
        init?.signal?.addEventListener("abort", () => {
          const err = new Error("aborted");
          err.name = "AbortError";
          reject(err);
        });
        return promise;
      }) as unknown as typeof fetch;

      const promise = fetchCityWeather("HN");
      const assertion = expect(promise).rejects.toThrow("Hết thời gian chờ dữ liệu thời tiết");
      jest.advanceTimersByTime(4000);
      await assertion;
    } finally {
      jest.useRealTimers();
    }
  });
});
