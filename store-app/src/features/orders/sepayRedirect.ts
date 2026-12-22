import { Linking, Platform } from "react-native";
import type { PaymentSession } from "@/types/api";

const ALLOWED_SEPAY_HOSTNAMES = new Set(["pay.sepay.vn", "pay-sandbox.sepay.vn"]);

function assertValidSepayCheckoutUrl(checkoutUrl: string): string {
  let parsed: URL;
  try {
    parsed = new URL(checkoutUrl);
  } catch {
    throw new Error("Đường dẫn cổng thanh toán SePay không hợp lệ.");
  }

  const hostname = parsed.hostname.toLowerCase();
  const isAllowedHost =
    ALLOWED_SEPAY_HOSTNAMES.has(hostname) || hostname.endsWith(".sepay.vn");

  if (parsed.protocol !== "https:" || !isAllowedHost) {
    throw new Error("Đường dẫn cổng thanh toán SePay không hợp lệ.");
  }

  return parsed.toString();
}

export async function submitSepayCheckoutForm(session: PaymentSession): Promise<void> {
  if (!session.checkoutUrl) {
    throw new Error("Không tìm thấy đường dẫn cổng thanh toán SePay.");
  }

  const checkoutUrl = assertValidSepayCheckoutUrl(session.checkoutUrl);

  if (Platform.OS === "web" && typeof document !== "undefined") {
    const form = document.createElement("form");
    form.method = "POST";
    form.action = checkoutUrl;
    form.target = "_blank";
    form.style.display = "none";

    const fields = session.formFields ?? {};
    for (const [key, value] of Object.entries(fields)) {
      const input = document.createElement("input");
      input.type = "hidden";
      input.name = key;
      input.value = value;
      form.appendChild(input);
    }

    document.body.appendChild(form);
    form.submit();
    document.body.removeChild(form);
    return;
  }

  const canOpen = await Linking.canOpenURL(checkoutUrl);
  if (!canOpen) {
    throw new Error("Không thể mở trình duyệt thanh toán SePay trên thiết bị này.");
  }
  await Linking.openURL(checkoutUrl);
}
