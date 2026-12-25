import { buildVibeSearchQueryString } from "./vibeSearchApi";

describe("vibeSearchApi helpers", () => {
  it("encodes Vietnamese query and clamps default limit", () => {
    expect(buildVibeSearchQueryString("  Váy đi tiệc tối Đà Lạt  ")).toBe(
      "?q=V%C3%A1y+%C4%91i+ti%E1%BB%87c+t%E1%BB%91i+%C4%90%C3%A0+L%E1%BA%A1t&limit=6",
    );
    expect(buildVibeSearchQueryString("công sở", 3)).toBe(
      "?q=c%C3%B4ng+s%E1%BB%9F&limit=3",
    );
  });
});
