import type { NavIcon } from '@/config/navigation'
import { BedIcon, CalendarIcon, HomeIcon, SearchIcon, StarIcon, TagIcon, UserIcon, type IconProps } from '@/ui'

const icons: Record<NavIcon, (props: IconProps) => React.JSX.Element> = {
  home: HomeIcon,
  calendar: CalendarIcon,
  bed: BedIcon,
  tag: TagIcon,
  star: StarIcon,
  search: SearchIcon,
  user: UserIcon,
}

export function NavIconFor({ icon, size = 20 }: { icon: NavIcon; size?: number }) {
  const Icon = icons[icon]
  return <Icon size={size} />
}
