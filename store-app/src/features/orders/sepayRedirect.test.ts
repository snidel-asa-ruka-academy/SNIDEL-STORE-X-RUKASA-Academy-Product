import { Linking, Platform } from "react-native";
import { submitSepayCheckoutForm } from "./sepayRedirect";
import type { PaymentSession } from "@/types/api";

function sessionWithUrl(checkoutUrl: string): PaymentSession {
  return {
    provider: "SEPAY",
    requiresRedirect: true,
    checkoutUrl,
    formFields: {},
  };
}

describe("submitSepayCheckoutForm checkoutUrl validation", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    Object.defineProperty(Platform, "OS", { value: "ios", configurable: true });
    jest.spyOn(Linking, "canOpenURL").mockResolvedValue(true);
    jest.spyOn(Linking, "openURL").mockResolvedValue(undefined as never);
  });

  it("rejects http URLs", async () => {
    await expect(
      submitSepayCheckoutForm(sessionWithUrl("http://pay.sepay.vn/v1/checkout/init"))
    ).rejects.toThrow("Đường dẫn cổng thanh toán SePay không hợp lệ.");
    expect(Linking.openURL).not.toHaveBeenCalled();
  });

  it("rejects non-SePay hosts", async () => {
    await expect(
      submitSepayCheckoutForm(sessionWithUrl("https://evil.example.com/checkout"))
    ).rejects.toThrow("Đường dẫn cổng thanh toán SePay không hợp lệ.");
    expect(Linking.openURL).not.toHaveBeenCalled();
  });

  it("rejects lookalike hosts that only end with sepay.vn as a suffix label", async () => {
    await expect(
      submitSepayCheckoutForm(sessionWithUrl("https://pay.sepay.vn.evil.example.com/checkout"))
    ).rejects.toThrow("Đường dẫn cổng thanh toán SePay không hợp lệ.");
    expect(Linking.openURL).not.toHaveBeenCalled();
  });

  it("accepts allowlisted SePay hosts", async () => {
    await submitSepayCheckoutForm(sessionWithUrl("https://pay-sandbox.sepay.vn/v1/checkout/init"));
    expect(Linking.openURL).toHaveBeenCalledWith("https://pay-sandbox.sepay.vn/v1/checkout/init");
  });
});
