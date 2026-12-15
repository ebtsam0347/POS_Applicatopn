package com.pos.catalog.repository;

import com.pos.catalog.entity.Product;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @Query("select p from Product p where upper(p.articleCode) = upper(:code)")
    Optional<Product> findByArticleCode(@Param("code") String code);

    Optional<Product> findByShopifyProductId(String shopifyProductId);

    /** Search by name, article, or any variant's SKU/barcode. */
    @Query("""
            select p from Product p
            where (:q = '' or lower(p.name) like lower(concat('%', :q, '%'))
                   or upper(p.articleCode) like upper(concat('%', :q, '%'))
                   or exists (select 1 from Variant v where v.productId = p.id
                              and (v.barcode = :q or upper(v.sku) = upper(:q))))
              and (:categoryId = 0 or p.categoryId = :categoryId)
              and (:activeOnly = false or p.active = true)
            """)
    Page<Product> search(@Param("q") String q, @Param("categoryId") long categoryId,
            @Param("activeOnly") boolean activeOnly, Pageable pageable);
}
