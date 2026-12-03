package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.domain.SourceHeaderMap;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SourceHeaderMapRepository extends JpaRepository<SourceHeaderMap, Long> {

    /** 이 데이터셋에서 이미 정해 둔 열 이름 연결 전부 */
    List<SourceHeaderMap> findBySourceNameAndDatasetCode(String sourceName, String datasetCode);

    Optional<SourceHeaderMap> findBySourceNameAndDatasetCodeAndRawHeader(String sourceName, String datasetCode, String rawHeader);
}
