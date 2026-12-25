import { getCareGuide } from "./careGuide";

describe("getCareGuide", () => {
  it("matches each material deterministically", () => {
    expect(getCareGuide("Ribbon Tweed Mini Dress").materialLabel).toBe("Tweed");
    expect(getCareGuide("Satin Bias Pleated Skirt").materialLabel).toBe("Lụa / Satin");
    expect(getCareGuide("Holiday Cable Knit Cardigan").materialLabel).toBe("Len / Dệt kim");
    expect(getCareGuide("Belted Wool Maxi Trench").materialLabel).toBe("Dạ / Coat");
    expect(getCareGuide("Ren guipure blouse").materialLabel).toBe("Ren / Lace");
    expect(getCareGuide("Áo khoác dạ nâu").materialLabel).toBe("Dạ / Coat");
    expect(getCareGuide("blush-shaggy-cardigan-slip").materialLabel).toBe("Len / Dệt kim");
    expect(getCareGuide("Ribbon Bow Pinafore").materialLabel).toBe("Cotton / Tổng hợp");
  });

  it("returns full guide with three pairing ideas", () => {
    const guide = getCareGuide("Ribbon Tweed Mini Dress");
    expect(guide.washTip.length).toBeGreaterThan(0);
    expect(guide.dryTip.length).toBeGreaterThan(0);
    expect(guide.ironTip.length).toBeGreaterThan(0);
    expect(guide.pairingIdeas).toHaveLength(3);
  });
});
