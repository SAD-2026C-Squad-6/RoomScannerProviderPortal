import { absoluteImageUrl, toRoomImages } from './mappers'

vi.mock('@/config/env', () => ({ env: { gatewayUrl: 'https://gateway.test' } }))

describe('image URL mapping', () => {
  it('joins a path to the gateway origin', () => {
    expect(absoluteImageUrl('/api/v1/catalogue/images/1')).toBe('https://gateway.test/api/v1/catalogue/images/1')
  })

  it('keeps absolute CDN URLs as they are', () => {
    expect(absoluteImageUrl('https://res.cloudinary.com/x.jpg')).toBe('https://res.cloudinary.com/x.jpg')
  })

  it('sorts by position and tolerates a missing list', () => {
    expect(toRoomImages(undefined)).toEqual([])
    const images = toRoomImages([
      { imageId: 'b', thumbnailUrl: '/t/b', fullUrl: '/f/b', position: 2 },
      { imageId: 'a', thumbnailUrl: '/t/a', fullUrl: '/f/a', position: 0 },
    ])
    expect(images.map((image) => [image.id, image.thumbnailUrl])).toEqual([
      ['a', 'https://gateway.test/t/a'],
      ['b', 'https://gateway.test/t/b'],
    ])
  })
})
