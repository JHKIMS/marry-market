import Image from "next/image";
import Link from "next/link";
import { formatWon, productTypeLabel, type Product } from "../../lib/catalog";

const categoryPhotos: Record<string, string> = {
  invitations: "/market/invitation.webp",
  "wedding-photography": "/market/wedding-photo.webp",
};

export function ProductPhoto({ product, detail = false }: { product: Product; detail?: boolean }) {
  const photo = categoryPhotos[product.category.slug];
  return (
    <div className={`product-photo${detail ? " product-photo-detail" : ""}`}>
      {photo ? (
        <Image src={photo} alt={`${product.category.name} 예시 이미지`} fill preload={detail}
          sizes={detail ? "(max-width: 760px) 100vw, 50vw" : "(max-width: 760px) 50vw, 300px"} />
      ) : (
        <span>{product.category.name}</span>
      )}
    </div>
  );
}

export function ProductCard({ product }: { product: Product }) {
  return (
    <Link className="catalog-card" href={`/products/${product.id}`}>
      <ProductPhoto product={product} />
      <div className="catalog-card-copy">
        <p className="catalog-muted">{product.category.name}</p>
        <h3>{product.name}</h3>
        <p className="catalog-price">{formatWon(product.basePrice)}</p>
        <p className="product-type">{productTypeLabel[product.type]}</p>
      </div>
    </Link>
  );
}
