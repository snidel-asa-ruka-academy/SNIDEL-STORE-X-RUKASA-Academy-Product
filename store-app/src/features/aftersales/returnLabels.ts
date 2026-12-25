import type {
  ReturnRequestStatus,
  ReturnRequestType,
} from "./types";

export function getReturnStatusLabel(status: ReturnRequestStatus): string {
  switch (status) {
    case "PENDING":
      return "Chờ duyệt";
    case "APPROVED":
      return "Đã duyệt";
    case "REJECTED":
      return "Từ chối";
    case "COMPLETED":
      return "Hoàn tất";
  }
}

export function getReturnTypeLabel(type: ReturnRequestType): string {
  switch (type) {
    case "EXCHANGE_SIZE":
      return "Đổi size";
    case "RETURN_REFUND":
      return "Hoàn tiền";
    case "DEFECT_REPORT":
      return "Báo lỗi";
  }
}
