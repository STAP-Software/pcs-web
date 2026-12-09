/**
 * @author Scott Michaels
 * Copyright (C) 2013 Thirty Meter Telescope Corporation. 
 * All Rights Reserved.
 */
package org.tmt.aps.peas.refBeamMap.model;

import java.util.Date;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

/**
 * Database Entity class representing a row in the RefBeamMap table.
 * @author smichaels
 *
 */
@Entity
@Table(name = "RefBeamMap")
@NamedQueries({
	@NamedQuery(
		    name = "findCurrentRefBeamMapId",
		    query = "SELECT rb.refBeamMapId FROM RefBeamMap rb " +
		            "INNER JOIN rb.centroidMap cm " +
		            "INNER JOIN rb.procedureRefBeamMapList prb " +
		            "INNER JOIN prb.procedure p " +
		            "INNER JOIN p.procedureType pt " +
		            "WHERE rb.instrumentId = :instrumentId " +
		            "AND cm.pupilMaskTypeId = :pupilMaskTypeId " +
		            "AND rb.filterTypeId = :filterTypeId " +
		            "AND rb.refBeamDefMapFlg = false " +
		            "AND pt.procedureTypeId = 8 " +
		            "ORDER BY rb.createDate DESC"
		),
		@NamedQuery(
		    name = "findCurrentSufsRefBeamMapId",
		    query = "SELECT rb.refBeamMapId FROM RefBeamMap rb " +
		            "INNER JOIN rb.centroidMap cm " +
		            "INNER JOIN rb.procedureRefBeamMapList prb " +
		            "INNER JOIN prb.procedure p " +
		            "INNER JOIN p.procedureType pt " +
		            "WHERE rb.instrumentId = :instrumentId " +
		            "AND cm.pupilMaskTypeId = :pupilMaskTypeId " +
		            "AND rb.sufsGroupNumber = :sufsGroupNumber " +
		            "AND rb.filterTypeId = :filterTypeId " +
		            "AND rb.refBeamDefMapFlg = false " +
		            "AND pt.procedureTypeId = 8 " +
		            "ORDER BY rb.createDate DESC"
		),
		@NamedQuery(
		    name = "findNewestRefBeamMapId",
		    query = "SELECT rb.refBeamMapId FROM RefBeamMap rb " +
		            "INNER JOIN rb.centroidMap cm " +
		            "INNER JOIN rb.procedureRefBeamMapList prb " +
		            "INNER JOIN prb.procedure p " +
		            "INNER JOIN p.procedureType pt " +
		            "WHERE rb.instrumentId = :instrumentId " +
		            "AND cm.pupilMaskTypeId = :pupilMaskTypeId " +
		            "AND rb.refBeamDefMapFlg = false " +
		            "AND pt.procedureTypeId = 8 " +
		            "ORDER BY rb.createDate DESC"
		),
		@NamedQuery(
		    name = "findNewestSufsRefBeamMapId",
		    query = "SELECT rb.refBeamMapId FROM RefBeamMap rb " +
		            "INNER JOIN rb.centroidMap cm " +
		            "INNER JOIN rb.procedureRefBeamMapList prb " +
		            "INNER JOIN prb.procedure p " +
		            "INNER JOIN p.procedureType pt " +
		            "WHERE rb.instrumentId = :instrumentId " +
		            "AND cm.pupilMaskTypeId = :pupilMaskTypeId " +
		            "AND rb.sufsGroupNumber = :sufsGroupNumber " +
		            "AND rb.refBeamDefMapFlg = false " +
		            "AND pt.procedureTypeId = 8 " +
		            "ORDER BY rb.createDate DESC"
		),
		@NamedQuery(
		    name = "findRefBeamMapByIdFull",
		    query = "SELECT rb FROM RefBeamMap rb " +
		            "INNER JOIN FETCH rb.centroidMap " +
		            "WHERE rb.refBeamMapId = :refBeamMapId"
			),
		@NamedQuery(
	        name = "findRefBeamDefMap",
	        query = "SELECT rb FROM RefBeamMap rb " +
	                "INNER JOIN FETCH rb.centroidMap " +   // no alias here
	                "WHERE rb.centroidMap.pupilMaskTypeId = :pupilMaskTypeId " +
	                "AND rb.refBeamDefMapFlg = true " +
	                "ORDER BY rb.createDate DESC"
	    )
})

public class RefBeamMap {

	@Id
	@SequenceGenerator(
		    name = "refBeamMap_gen",
		    sequenceName = "hibernate_sequence",
		    allocationSize = 1
		)
	@GeneratedValue(
		    strategy = GenerationType.SEQUENCE,
		    generator = "refBeamMap_gen"
		)
	private Long refBeamMapId;

	private Long instrumentId;
	
	private Long filterTypeId;
	
	private Integer sufsGroupNumber;
	
	boolean refBeamDefMapFlg;
		
	@Temporal(TemporalType.TIMESTAMP)
	private Date createDate;
	
	@ManyToOne(fetch = FetchType.LAZY, cascade = CascadeType.ALL)
	@JoinColumn (name="centroidMapId")
	private CentroidMap centroidMap;

	@OneToMany (fetch = FetchType.LAZY, mappedBy="refBeamMap")
	private List<ProcedureRefBeamMap> procedureRefBeamMapList;

	
	public Long getRefBeamMapId() {
		return refBeamMapId;
	}

	public void setRefBeamMapId(Long refBeamMapId) {
		this.refBeamMapId = refBeamMapId;
	}

	
	
	public Long getInstrumentId() {
		return instrumentId;
	}

	public void setInstrumentId(Long instrumentId) {
		this.instrumentId = instrumentId;
	}

	public boolean isRefBeamDefMapFlg() {
		return refBeamDefMapFlg;
	}

	public void setRefBeamDefMapFlg(boolean refBeamDefMapFlg) {
		this.refBeamDefMapFlg = refBeamDefMapFlg;
	}

	public Date getCreateDate() {
		return createDate;
	}

	public void setCreateDate(Date createDate) {
		this.createDate = createDate;
	}

	public CentroidMap getCentroidMap() {
		return centroidMap;
	}

	public void setCentroidMap(CentroidMap centroidMap) {
		this.centroidMap = centroidMap;
	}

	public Long getFilterTypeId() {
		return filterTypeId;
	}

	public void setFilterTypeId(Long filterTypeId) {
		this.filterTypeId = filterTypeId;
	}

	public Integer getSufsGroupNumber() {
		return sufsGroupNumber;
	}

	public void setSufsGroupNumber(Integer sufsGroupNumber) {
		this.sufsGroupNumber = sufsGroupNumber;
	}

	public boolean isNewRecord() {
		return refBeamMapId == null;
	}

	public List<ProcedureRefBeamMap> getProcedureRefBeamMapList() {
		return procedureRefBeamMapList;
	}

	public void setProcedureRefBeamMapList(List<ProcedureRefBeamMap> procedureRefBeamMapList) {
		this.procedureRefBeamMapList = procedureRefBeamMapList;
	}




}
