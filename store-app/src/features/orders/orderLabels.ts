import type { BadgeTone } from "@/components/ui";
import type { OrderStatus, PaymentStatus, ShipmentStatus } from "@/types/api";

export function getOrderStatusMeta(status: OrderStatus): {
  label: string;
  tone: BadgeTone;
} {
  switch (status) {
    case "PENDING":
      return { label: "Chờ xác nhận", tone: "blush" };
    case "CONFIRMED":
      return { label: "Đã xác nhận", tone: "lavender" };
    case "SHIPPING":
      return { label: "Đang giao", tone: "sky" };
    case "COMPLETED":
      return { label: "Hoàn tất", tone: "mint" };
    case "CANCELLED":
      return { label: "Đã hủy", tone: "cream" };
    case "REJECTED":
      return { label: "Từ chối", tone: "blush" };
    case "DELIVERY_FAILED":
      return { label: "Giao thất bại", tone: "blush" };
  }
}

export function getPaymentStatusMeta(status: PaymentStatus): {
  label: string;
  tone: BadgeTone;
} {
  switch (status) {
    case "UNPAID":
      return { label: "Chưa thanh toán", tone: "blush" };
    case "PARTIALLY_PAID":
      return { label: "Đặt cọc một phần", tone: "lavender" };
    case "PAID":
      return { label: "Đã thanh toán", tone: "mint" };
    case "FAILED":
      return { label: "Thanh toán lỗi", tone: "blush" };
    case "PARTIALLY_REFUNDED":
      return { label: "Hoàn tiền một phần", tone: "lavender" };
    case "REFUNDED":
      return { label: "Đã hoàn tiền", tone: "cream" };
  }
}

export function getShipmentStatusLabel(status: ShipmentStatus): string {
  switch (status) {
    case "CREATED":
      return "Đã tạo vận đơn";
    case "IN_TRANSIT":
      return "Đang trung chuyển";
    case "DELIVERED":
      return "Đã giao thành công";
    case "FAILED":
      return "Giao hàng thất bại";
    case "RETURNED":
      return "Đã hoàn kho";
  }
}
