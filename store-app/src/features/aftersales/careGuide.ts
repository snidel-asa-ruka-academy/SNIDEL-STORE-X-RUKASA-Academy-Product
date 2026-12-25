export interface CareGuide {
  materialLabel: string;
  washTip: string;
  dryTip: string;
  ironTip: string;
  pairingIdeas: string[];
}

interface CareRule extends CareGuide {
  pattern: RegExp;
}

/** Diacritics stripped so "Lụa", "lua", "DẠ" all match the same rule. */
function normalize(input: string): string {
  return input
    .toLowerCase()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/đ/g, "d");
}

const CARE_RULES: CareRule[] = [
  {
    pattern: /\btweed\b/,
    materialLabel: "Tweed",
    washTip: "Giặt khô hoặc giặt tay nước lạnh dưới 30°C với bột giặt dịu nhẹ, không vò mạnh để giữ sợi dệt.",
    dryTip: "Phơi trên móc áo ở nơi thoáng mát, tránh ánh nắng trực tiếp và không sấy nhiệt.",
    ironTip: "Ủi ở nhiệt độ thấp với khăn lót mỏng phủ lên bề mặt vải.",
    pairingIdeas: [
      "Mix cùng sơ mi lụa trắng và giày Mary Jane cho ngày đầu thu.",
      "Khoác cùng chân váy satin chảy và túi da nhỏ cho buổi hẹn tối.",
      "Phối cùng quần âu ống suông và khăn len mỏng cho tiết trời se lạnh.",
    ],
  },
  {
    pattern: /\bren\b|\blace\b|guipure/,
    materialLabel: "Ren / Lace",
    washTip: "Giặt tay nhẹ nhàng trong túi lưới với nước lạnh, không ngâm lâu và không dùng chất tẩy.",
    dryTip: "Vắt nhẹ bằng khăn bông rồi phơi ngang, giữ phom các chi tiết ren.",
    ironTip: "Ủi nhiệt thấp qua khăn lót hoặc hơi nước nhẹ để tránh xước ren.",
    pairingIdeas: [
      "Phối cùng blazer dạ cứng cáp để cân bằng nét mềm mại cho mùa đông.",
      "Kết hợp chân váy midi cùng tông và bốt cổ thấp cho mùa xuân.",
      "Phủ ngoài áo thun cotton và quần jeans ống rộng cho phong cách ban ngày.",
    ],
  },
  {
    pattern: /\bda\b|\bcoat\b|trench|blazer|parka|outerwear/,
    materialLabel: "Dạ / Coat",
    washTip: "Giặt khô chuyên nghiệp, hoặc chải sạch bụi và giặt tay cục bộ bằng khăn ẩm ấm.",
    dryTip: "Treo trên móc rộng giữ vai áo, để khô tự nhiên nơi thoáng gió.",
    ironTip: "Ủi hơi nước ở nhiệt trung bình, lót khăn mỏng tại các đường may.",
    pairingIdeas: [
      "Khoác cùng áo len cổ lọ và bốt da cao cổ cho ngày đông lạnh.",
      "Phối cùng chân váy dệt kim dài và túi đeo vai nhỏ cho mùa thu.",
      "Diện cùng quần âu ống rộng và khăn quàng lụa cho dịp cuối tuần.",
    ],
  },
  {
    pattern: /\blua\b|\bsatin\b|\bsilk\b|bias/,
    materialLabel: "Lụa / Satin",
    washTip: "Giặt tay riêng bằng nước lạnh dưới 30°C với sữa tắm hoặc bột giặt dịu nhẹ, không vắt xoắn.",
    dryTip: "Phơi ngang trong bóng râm hoặc treo lên ngay khi còn ẩm để tránh vết nhăn.",
    ironTip: "Ủi mặt trái ở nhiệt thấp nhất, không phun nước trực tiếp lên mặt lụa.",
    pairingIdeas: [
      "Phối cùng áo len mỏng khoác ngoài cho mùa thu nhẹ nhàng.",
      "Kết hợp blazer dạ và bốt thấp cho buổi tiệc mùa đông.",
      "Diện cùng áo thun cotton trắng và sandal mảnh cho mùa hè.",
    ],
  },
  {
    pattern: /\blen\b|knit|wool|cable|cardigan|det kim/,
    materialLabel: "Len / Dệt kim",
    washTip: "Giặt tay nước lạnh dưới 30°C với dầu giặt len, không vắt xoắn và không treo khi ướt.",
    dryTip: "Cuộn khăn bông thấm bớt nước rồi phơi ngang trên mặt phẳng để giữ phom.",
    ironTip: "Ủi hơi nước ở nhiệt thấp hoặc làm phẳng nhẹ bằng lòng bàn tay.",
    pairingIdeas: [
      "Phối cùng chân váy satin và bốt cổ thấp cho mùa thu.",
      "Khoác ngoài sơ mi trắng và quần jeans cho ngày đông cuối tuần.",
      "Mix cùng chân váy tweed và giày da mềm cho buổi hẹn tối.",
    ],
  },
];

const DEFAULT_GUIDE: CareGuide = {
  materialLabel: "Cotton / Tổng hợp",
  washTip: "Giặt máy chế độ nhẹ ở nhiệt độ dưới 30°C, lộn mặt trái và giặt cùng các món cùng màu.",
  dryTip: "Phơi trong bóng râm hoặc sấy ở nhiệt độ thấp để giữ màu vải.",
  ironTip: "Ủi ở nhiệt trung bình, lộn mặt trái trước khi ủi.",
  pairingIdeas: [
    "Phối cùng quần jeans ống rộng và giày sneaker trắng cho ngày thường.",
    "Kết hợp blazer mỏng và túi đeo chéo nhỏ cho mùa thu.",
    "Mix cùng chân váy midi và sandal mảnh cho mùa hè.",
  ],
};

/** Deterministic material matcher over product name, category, description and styling note. */
export function getCareGuide(input: string): CareGuide {
  const haystack = normalize(input ?? "");
  for (const rule of CARE_RULES) {
    if (rule.pattern.test(haystack)) {
      const { pattern: _pattern, ...guide } = rule;
      return guide;
    }
  }
  return DEFAULT_GUIDE;
}
