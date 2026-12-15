package com.pos.catalog.repository;

import com.pos.catalog.entity.Variant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VariantRepository extends JpaRepository<Variant, Long> {

    List<Variant> findByProductIdOrderBySizeAscColourAsc(long productId);

    List<Variant> findByProductIdIn(Collection<Long> productIds);

    Optional<Variant> findByBarcode(String barcode);

    @Query("select v from Variant v where upper(v.sku) = upper(:sku)")
    Optional<Variant> findBySku(@Param("sku") String sku);

    Optional<Variant> findByShopifyVariantId(String shopifyVariantId);

    @Query("""
            select v from Variant v where v.productId = :productId
              and lower(v.size) = lower(:size) and lower(v.colour) = lower(:colour)
            """)
    Optional<Variant> findOption(@Param("productId") long productId, @Param("size") String size,
            @Param("colour") String colour);

    /** For label printing and quick search: name, article, SKU or barcode. */
    @Query("""
            select v from Variant v, Product p
            where p.id = v.productId and v.active = true
              and (lower(p.name) like lower(concat('%', :q, '%'))
                   or upper(p.articleCode) like upper(concat('%', :q, '%'))
                   or upper(v.sku) like upper(concat('%', :q, '%'))
                   or v.barcode = :q)
            order by p.name, v.colour, v.size
            """)
    List<Variant> quickSearch(@Param("q") String q, Pageable pageable);

    @Query(value = "select nextval('catalog.barcode_seq')", nativeQuery = true)
    long nextBarcodeNumber();
}
