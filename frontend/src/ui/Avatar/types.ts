export interface AvatarProps {
  /** Business name; its initials show when there is no image. */
  name: string
  /** Logo URL (Cloudinary). */
  imageUrl?: string | null
  /** Pixel size of the circle. */
  size?: number
  className?: string
}
