export type UserRole = "CUSTOMER" | "STAFF" | "ADMIN";

export type UserStatus = "ACTIVE" | "LOCKED";

export type CatalogStatus = "ACTIVE" | "HIDDEN";

export type EditLabel = "ASA_EDIT" | "RUKA_EDIT" | "DUO_EDIT";

export type OrderStatus =
  | "PENDING"
  | "CONFIRMED"
  | "SHIPPING"
  | "COMPLETED"
  | "CANCELLED"
  | "REJECTED"
  | "DELIVERY_FAILED";

export type PaymentMethod = "COD" | "SEPAY";

export type PaymentStatus =
  | "UNPAID"
  | "PARTIALLY_PAID"
  | "PAID"
  | "FAILED"
  | "PARTIALLY_REFUNDED"
  | "REFUNDED";

export type PaymentTransactionType = "PAYMENT" | "REFUND";

export type PaymentTransactionStatus =
  | "INITIATED"
  | "PENDING"
  | "SUCCEEDED"
  | "FAILED"
  | "CANCELLED"
  | "EXPIRED"
  | "AMOUNT_MISMATCH";

export type ShipmentStatus =
  | "CREATED"
  | "IN_TRANSIT"
  | "DELIVERED"
  | "FAILED"
  | "RETURNED";

export type ActorType = "CUSTOMER" | "STAFF" | "ADMIN" | "SYSTEM" | "PAYMENT";

export type NotificationType =
  | "ORDER_PLACED"
  | "ORDER_CONFIRMED"
  | "ORDER_SHIPPING"
  | "ORDER_COMPLETED"
  | "ORDER_CANCELLED"
  | "ORDER_REJECTED"
  | "DELIVERY_FAILED"
  | "PAYMENT_SUCCEEDED"
  | "PAYMENT_FAILED";

export interface AuthSyncRequest {
  fullName?: string;
  phone?: string;
}

export interface UpdateProfileRequest {
  fullName: string;
  phone?: string | null;
}

export interface UserProfile {
  id: number;
  firebaseUid: string;
  email: string;
  fullName: string;
  phone?: string | null;
  avatarUrl?: string | null;
  role: UserRole;
  status: UserStatus;
  createdAt: string;
}

export interface Address {
  id: number;
  recipientName: string;
  phone: string;
  province: string;
  district?: string | null;
  ward: string;
  streetLine: string;
  isDefault: boolean;
}

export interface UpsertAddressRequest {
  recipientName: string;
  phone: string;
  province: string;
  district?: string | null;
  ward: string;
  streetLine: string;
  isDefault?: boolean;
}

export interface Category {
  id: number;
  name: string;
  slug: string;
  description?: string | null;
  displayOrder: number;
  status: CatalogStatus;
}

export interface ProductImage {
  id: number;
  colorName?: string | null;
  imageUrl: string;
  altText?: string | null;
  isPrimary: boolean;
  displayOrder: number;
}

export interface ProductVariant {
  id: number;
  sku: string;
  colorName: string;
  colorHex?: string | null;
  size: string;
  price: number;
  compareAtPrice?: number | null;
  stock: number;
  status: CatalogStatus;
}

export interface ProductSummary {
  id: number;
  name: string;
  slug: string;
  categoryName: string;
  editionCode?: string | null;
  editLabel?: string | null;
  basePrice: number;
  primaryImageUrl?: string | null;
  inStock: boolean;
  status: CatalogStatus;
}

export interface ProductDetail {
  id: number;
  name: string;
  slug: string;
  category: Category;
  editionCode?: string | null;
  editLabel?: string | null;
  description?: string | null;
  stylingNote?: string | null;
  basePrice: number;
  status: CatalogStatus;
  variants: ProductVariant[];
  images: ProductImage[];
}

export interface CartItem {
  id: number;
  variantId: number;
  productId: number;
  productName: string;
  productSlug: string;
  sku: string;
  colorName: string;
  size: string;
  imageUrl?: string | null;
  unitPrice: number;
  quantity: number;
  availableStock: number;
  lineTotal: number;
}

export interface Cart {
  items: CartItem[];
  totalQuantity: number;
  subtotal: number;
}

export interface AddCartItemRequest {
  variantId: number;
  quantity: number;
}

export interface UpdateCartItemRequest {
  quantity: number;
}

export interface PlaceOrderRequest {
  addressId?: number | null;
  recipientName?: string | null;
  recipientPhone?: string | null;
  shippingAddress?: string | null;
  paymentMethod: PaymentMethod;
  note?: string | null;
  voucherCode?: string | null;
}

export interface GuestOrderItemInput {
  variantId: number;
  quantity: number;
}

export interface PlaceGuestOrderRequest {
  guestEmail: string;
  guestPhone: string;
  recipientName: string;
  recipientPhone: string;
  shippingAddress: string;
  paymentMethod: PaymentMethod;
  note?: string | null;
  items: GuestOrderItemInput[];
}

export interface OrderItem {
  id: number;
  productId: number;
  variantId: number;
  productName: string;
  sku: string;
  colorName: string;
  size: string;
  imageUrl?: string | null;
  unitPrice: number;
  quantity: number;
  lineTotal: number;
}

export interface OrderStatusHistoryItem {
  fromStatus?: OrderStatus | null;
  toStatus: OrderStatus;
  actorType: ActorType;
  reason?: string | null;
  createdAt: string;
}

export interface Shipment {
  id: number;
  carrier: string;
  trackingCode?: string | null;
  status: ShipmentStatus;
  shippingFeeActual: number;
  codAmount: number;
  codCollectedAt?: string | null;
  codRemittedAt?: string | null;
  shippedAt?: string | null;
  deliveredAt?: string | null;
  createdAt: string;
}

export interface Order {
  orderCode: string;
  status: OrderStatus;
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  paymentExpiresAt?: string | null;
  subtotal: number;
  shippingFee: number;
  discountAmount: number;
  totalAmount: number;
  recipientName: string;
  recipientPhone: string;
  shippingAddress: string;
  note?: string | null;
  cancelReason?: string | null;
  cancelledBy?: ActorType | null;
  items: OrderItem[];
  shipments?: Shipment[];
  statusHistory?: OrderStatusHistoryItem[];
  createdAt: string;
}

export interface OrderSummary {
  orderCode: string;
  status: OrderStatus;
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  totalAmount: number;
  itemCount: number;
  createdAt: string;
}

export interface PaymentSession {
  provider: PaymentMethod;
  requiresRedirect: boolean;
  checkoutUrl?: string | null;
  formFields?: Record<string, string> | null;
}

export interface PlaceOrderResponse {
  order: Order;
  payment: PaymentSession;
}

export interface CancelOrderRequest {
  reason?: string | null;
}

export interface UpdateShippingAddressRequest {
  recipientName: string;
  recipientPhone: string;
  shippingAddress: string;
  note?: string | null;
}

export interface GuestOrderLookupRequest {
  orderCode: string;
  contact: string;
}

export interface PaymentStatusResponse {
  orderCode: string;
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  amount: number;
  paidAt?: string | null;
}

export interface NotificationItem {
  id: number;
  type: NotificationType;
  title: string;
  body: string;
  referenceCode?: string | null;
  isRead: boolean;
  createdAt: string;
}
